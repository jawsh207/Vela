/**
 * Loom's reader mode: the article's own text, pulled out of its page, with the pictures kept and
 * the navigation, ads and scripts left behind. The text is selectable, can be read aloud, and the
 * original page is always one tap away.
 */
package app.vela.launcher.ui

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import app.vela.launcher.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.RssFeed
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.vela.launcher.data.FeedItem
import app.vela.launcher.feed.ArticleHtml
import app.vela.launcher.feed.ReaderArticle
import app.vela.launcher.feed.ReaderBlock
import app.vela.launcher.feed.ReaderExtractor
import app.vela.launcher.util.Passage
import app.vela.launcher.util.RemoteImages
import app.vela.launcher.util.Speaker
import app.vela.launcher.util.formatRelative
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private sealed interface ReaderState {
    data object Loading : ReaderState

    /** The article; [fromFeed] when its page couldn't be read and this is what the feed says of it. */
    data class Ready(val article: ReaderArticle, val fromFeed: Boolean = false) : ReaderState
    data object Failed : ReaderState
}

/** One article in the reader: its text and pictures, with listen, star, share and mark read. */
@Composable
fun ArticleReaderScreen(
    item: FeedItem,
    textScale: Float,
    starred: Boolean,
    read: Boolean,
    onClose: () -> Unit,
    onOpenOriginal: () -> Unit,
    onShare: () -> Unit,
    onSetStar: (Boolean) -> Unit,
    onSetRead: (Boolean) -> Unit,
    /** Fetches the story's text from its feed, for when its web page can't be read. */
    feedText: suspend (FeedItem) -> String?,
) {
    val context = LocalContext.current
    val byPrefix = stringResource(R.string.reader_by)
    val speaker = remember { Speaker(context) }
    DisposableEffect(speaker) { onDispose { speaker.shutdown() } }

    var state by remember(item.id) { mutableStateOf<ReaderState>(ReaderState.Loading) }
    LaunchedEffect(item.id) {
        val page = item.link?.let { ReaderExtractor.load(it).getOrNull() }
        state = if (page != null) {
            ReaderState.Ready(page)
        } else {
            ReaderExtractor.fromFeed(item.title, feedText(item), item.summary, item.link)
                ?.let { ReaderState.Ready(it, fromFeed = true) }
                ?: ReaderState.Failed
        }
    }

    val reading = state as? ReaderState.Ready
    var menuOpen by remember { mutableStateOf(false) }
    val linkColor = MaterialTheme.colorScheme.primary
    // The article's HTML is turned into blocks once, the same way Loom's reader does it: headings,
    // paragraphs and pictures, and also the links, lists, captions, code, tables and dividers that
    // a plain-text extraction would throw away.
    // Away from the screen's own thread, since a long article takes a while; null until it's done.
    val parsed by produceState<List<ReaderBlock>?>(null, reading, linkColor, item.id) {
        value = reading?.let { ready ->
            withContext(Dispatchers.Default) {
                ArticleHtml(linkColor).parse(
                    html = ready.article.html,
                    baseUrl = ready.article.baseUrl,
                    title = item.title,
                )
            }
        }
    }
    val blocks = parsed.orEmpty()

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(Modifier.fillMaxSize()) {
            BackTopBar(
                title = item.sourceName,
                onBack = onClose,
                actions = {
                    if (reading != null && parsed != null) {
                        IconButton(
                            onClick = {
                                when {
                                    speaker.speaking -> speaker.pause()
                                    speaker.started -> speaker.resume()
                                    else -> speaker.start(passagesOf(item, reading.article, blocks, byPrefix))
                                }
                            },
                        ) {
                            Icon(
                                when {
                                    speaker.speaking -> Icons.Rounded.Pause
                                    speaker.started -> Icons.Rounded.PlayArrow
                                    else -> Icons.Rounded.RecordVoiceOver
                                },
                                contentDescription = stringResource(
                                    when {
                                        speaker.speaking -> R.string.pause_reading
                                        speaker.started -> R.string.resume_reading
                                        else -> R.string.listen
                                    },
                                ),
                            )
                        }
                    }
                    IconButton(onClick = { onSetStar(!starred) }) {
                        Icon(
                            if (starred) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            contentDescription = stringResource(if (starred) R.string.unstar else R.string.star),
                            tint = if (starred) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    // Share and mark read live here rather than taking buttons of their own.
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.more_options))
                        }
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.share)) },
                                leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    onShare()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(if (read) R.string.mark_unread else R.string.mark_read)) },
                                leadingIcon = {
                                    Icon(
                                        if (read) Icons.Rounded.CheckCircle else Icons.Rounded.Check,
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    menuOpen = false
                                    onSetRead(!read)
                                },
                            )
                        }
                    }
                },
            )

            when (val current = if (reading != null && parsed == null) ReaderState.Loading else state) {
                ReaderState.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                    LoadingIndicator()
                }

                ReaderState.Failed -> EmptyState(
                    icon = Icons.Rounded.RssFeed,
                    title = stringResource(R.string.reader_failed),
                    body = stringResource(R.string.reader_failed_body),
                    action = {
                        TextButton(onClick = onOpenOriginal) { Text(stringResource(R.string.open_original)) }
                    },
                )

                is ReaderState.Ready -> Box(Modifier.fillMaxSize()) {
                    val scroll = rememberScrollState()
                    // Where each block sits in the article, to keep the one being read on screen.
                    val places = remember(item.id) { HashMap<Int, IntRange>() }
                    LaunchedEffect(speaker.block, speaker.speaking) {
                        if (!speaker.speaking) return@LaunchedEffect
                        if (speaker.block < 0) {
                            scroll.animateScrollTo(0)
                            return@LaunchedEffect
                        }
                        val place = places[speaker.block] ?: return@LaunchedEffect
                        val seen = scroll.value..scroll.value + scroll.viewportSize
                        if (place.first !in seen || place.last !in seen) scroll.animateScrollTo(place.first)
                    }
                    SelectionContainer {
                        Column(
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(scroll)
                                .padding(
                                    start = PageGutter,
                                    end = PageGutter,
                                    top = 8.dp,
                                    bottom = 88.dp,
                                ),
                        ) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontSize = 26.sp * textScale,
                                    lineHeight = 32.sp * textScale,
                                ),
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = buildString {
                                    append(item.sourceName)
                                    current.article.byline?.let { byline ->
                                        append("  ·  ")
                                        append(byline)
                                    }
                                    item.publishedAt?.let { published ->
                                        append("  ·  ")
                                        append(formatRelative(context, published, System.currentTimeMillis()))
                                    }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(16.dp))
                            if (current.fromFeed) FromFeedNote(onOpenOriginal.takeIf { item.link != null })

                            val body = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = 17.sp * textScale,
                                lineHeight = 26.sp * textScale,
                            )
                            blocks.forEachIndexed { index, block ->
                                Box(
                                    Modifier.onPlaced { at ->
                                        val top = at.positionInParent().y.roundToInt()
                                        places[index] = top..top + at.size.height
                                    },
                                ) {
                                    ReaderBlockView(block, body, linkColor, textScale)
                                }
                            }
                        }
                    }
                    BackToTopButton(
                        position = { scroll.value.toLong() },
                        onTop = { scroll.animateScrollTo(0) },
                        modifier = Modifier.align(Alignment.BottomEnd),
                    )
                }
            }
        }
    }
}

@Composable
private fun ReaderBlockView(
    block: ReaderBlock,
    body: androidx.compose.ui.text.TextStyle,
    linkColor: androidx.compose.ui.graphics.Color,
    textScale: Float,
) {
    when (block) {
        is ReaderBlock.Paragraph -> Text(
            text = block.text,
            style = body,
            modifier = Modifier.padding(top = 10.dp),
        )

        is ReaderBlock.Heading -> Text(
            text = block.text,
            style = MaterialTheme.typography.headlineSmall.copy(
                fontSize = (if (block.level <= 2) 22f else 19f).sp * textScale,
                lineHeight = (if (block.level <= 2) 28f else 25f).sp * textScale,
            ),
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 14.dp, bottom = 2.dp),
        )

        is ReaderBlock.Image -> ReaderImage(
            url = block.url,
            alt = block.alt,
            caption = block.caption,
            modifier = Modifier.fillMaxWidth(),
        )

        is ReaderBlock.Quote -> Row(
            Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .padding(top = 10.dp),
        ) {
            Box(
                Modifier
                    .width(3.dp)
                    .fillMaxHeight()
                    .background(linkColor, RoundedCornerShape(2.dp)),
            )
            Text(
                text = block.text,
                modifier = Modifier.padding(start = 12.dp),
                style = body,
                fontStyle = FontStyle.Italic,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        is ReaderBlock.ListItem -> Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 6.dp, start = (block.depth * 18).dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(text = block.marker, style = body, color = linkColor)
            Text(text = block.text, style = body)
        }

        is ReaderBlock.Code -> Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Text(
                text = block.text,
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(14.dp),
                style = body.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 14.sp * textScale,
                    lineHeight = 20.sp * textScale,
                ),
            )
        }

        is ReaderBlock.Table -> Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Column(
                Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(12.dp),
            ) {
                block.rows.forEachIndexed { index, row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        row.forEach { cell ->
                            Text(
                                text = cell,
                                modifier = Modifier.width(140.dp),
                                style = MaterialTheme.typography.bodyMedium.let { style ->
                                    if (index == 0) style.copy(fontWeight = FontWeight.Bold)
                                    else style
                                },
                            )
                        }
                    }
                    if (index < block.rows.lastIndex) {
                        HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    }
                }
            }
        }

        is ReaderBlock.Embed -> {
            val uri = LocalUriHandler.current
            OutlinedButton(
                onClick = { runCatching { uri.openUri(block.url) } },
                modifier = Modifier.padding(top = 10.dp),
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.reader_open_media))
            }
        }

        ReaderBlock.Divider -> HorizontalDivider(Modifier.padding(vertical = 14.dp))
    }
}

@Composable
private fun ReaderImage(
    url: String,
    alt: String?,
    caption: AnnotatedString?,
    modifier: Modifier,
) {
    var bitmap by remember(url) { mutableStateOf<ImageBitmap?>(RemoteImages.cached(url)) }
    // A picture that arrives while reading fades in rather than appearing in one frame.
    val appear = remember(url) { Animatable(if (bitmap != null) 1f else 0f) }
    // Fetched once it is within a screen or so of being seen, not all of them as the article opens.
    var near by remember(url) { mutableStateOf(bitmap != null) }
    LaunchedEffect(url, near) {
        if (!near) return@LaunchedEffect
        if (bitmap == null) bitmap = RemoteImages.load(url)
        if (bitmap != null) appear.animateTo(1f, tween(220))
    }
    val image = bitmap
    if (image == null) {
        Spacer(
            modifier
                .height(1.dp)
                .onGloballyPositioned { at ->
                    if (!near && at.positionInRoot().y < at.findRootCoordinates().size.height * 2) near = true
                },
        )
        return
    }
    Column(
        modifier
            .padding(top = 12.dp)
            .graphicsLayer { alpha = appear.value },
    ) {
        Image(
            bitmap = image,
            contentDescription = alt,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentScale = ContentScale.FillWidth,
        )
        caption?.let { text ->
            Text(
                text = text,
                modifier = Modifier.padding(top = 6.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Says that this is the feed's own text rather than the page's, with a way to the page. */
@Composable
private fun FromFeedNote(onOpenOriginal: (() -> Unit)?) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = if (onOpenOriginal == null) 14.dp else 4.dp)) {
            Text(stringResource(R.string.reader_from_feed), style = MaterialTheme.typography.bodyMedium)
            if (onOpenOriginal != null) {
                TextButton(onClick = onOpenOriginal) { Text(stringResource(R.string.open_original)) }
            }
        }
    }
}

/**
 * What to read out: the title with the author, then every block that has words worth hearing. Code,
 * tables and pictures are left out.
 */
private fun passagesOf(
    item: FeedItem,
    article: ReaderArticle,
    blocks: List<ReaderBlock>,
    /** "By %1\$s" in the phone's language. */
    byPrefix: String,
): List<Passage> = buildList {
    val byline = article.byline?.let { ". " + byPrefix.format(it) }.orEmpty()
    add(Passage(-1, item.title + byline))
    blocks.forEachIndexed { index, block ->
        when (block) {
            is ReaderBlock.Paragraph -> add(Passage(index, block.text.text))
            is ReaderBlock.Heading -> add(Passage(index, block.text.text))
            is ReaderBlock.Quote -> add(Passage(index, block.text.text))
            is ReaderBlock.ListItem -> add(Passage(index, block.text.text))
            is ReaderBlock.Code, is ReaderBlock.Table, is ReaderBlock.Image,
            is ReaderBlock.Embed, ReaderBlock.Divider -> Unit
        }
    }
}
