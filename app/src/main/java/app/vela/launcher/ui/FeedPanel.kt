/**
 * The feed, a full-screen page pulled in from the left edge.
 *
 * Top to bottom: the widget the user chose, an "up next" card built from the next alarm and the
 * coming week of calendar events, then the articles themselves, filterable to unread or starred and
 * grouped by day.
 *
 * An article opens with a tap; a long press brings up what Loom puts behind its article menu: star,
 * mark read, share the link, or have it read aloud.
 */
package app.vela.launcher.ui

import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.ZoneId
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.derivedStateOf
import app.vela.launcher.R
import androidx.compose.ui.res.stringResource
import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.AbsoluteRoundedCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RssFeed
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.vela.launcher.data.AgendaItem
import app.vela.launcher.data.AgendaKind
import app.vela.launcher.data.FeedItem
import app.vela.launcher.data.FeedSource
import app.vela.launcher.data.FeedState
import app.vela.launcher.feed.dayOf
import app.vela.launcher.feed.storiesByDay
import app.vela.launcher.util.RemoteImages
import app.vela.launcher.util.Speaker
import app.vela.launcher.util.formatAgendaDay
import app.vela.launcher.util.formatAgendaTime
import app.vela.launcher.util.formatCountdown
import app.vela.launcher.util.formatDayHeader
import app.vela.launcher.util.formatRelative
import app.vela.launcher.util.shareLink

private enum class FeedFilter { ALL, UNREAD, STARRED }

/** The picture beside a story in the list. */
private val ThumbnailSize = 74.dp

/** More pixels than any one item in the list is tall, to turn "item and offset" into one number. */
private const val LIST_ITEM_STEP = 1_000_000L

/** The feed panel: the widget and Coming up card at the top, then stories grouped by day. */
@Composable
fun FeedPanel(
    /** How far the feed is in, 0 to 1; read only while drawing, so sliding never recomposes it. */
    fraction: () -> Float,
    agenda: List<AgendaItem>,
    hasCalendar: Boolean,
    feedState: FeedState,
    sources: List<FeedSource>,
    starred: Set<String>,
    read: Set<String>,
    largeImages: Boolean,
    widgetFirst: Boolean,
    widgetSlot: @Composable () -> Unit,
    onRefresh: () -> Unit,
    onGrantCalendar: () -> Unit,
    onManageSources: () -> Unit,
    onOpenLink: (String) -> Unit,
    onOpenArticle: (FeedItem) -> Unit,
    onSetStar: (id: String, starred: Boolean) -> Unit,
    onSetRead: (id: String, read: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    /** The open article, drawn over the list and inside the same sheet; null shows the list. */
    article: (@Composable () -> Unit)? = null,
) {
    val shown by remember { derivedStateOf { fraction() > 0.002f } }
    if (!shown) return

    val bottomInset = WindowInsets.systemBars.asPaddingValues().calculateBottomPadding()
    val context = LocalContext.current
    val speaker = remember { Speaker(context) }
    DisposableEffect(speaker) { onDispose { speaker.shutdown() } }

    // The article has a voice of its own, and the two mustn't speak at once.
    val articleOpen = article != null
    LaunchedEffect(articleOpen) { if (articleOpen) speaker.stop() }

    var filter by remember { mutableStateOf(FeedFilter.ALL) }
    // A source's folder is its category. Null shows every source; no folders means no category row.
    var category by remember { mutableStateOf<String?>(null) }
    var actionsFor by remember { mutableStateOf<FeedItem?>(null) }

    val categories = remember(sources) {
        sources.mapNotNull { it.folder?.trim()?.takeIf { name -> name.isNotEmpty() } }
            .distinct()
            .sorted()
    }
    // A category removed in Feed sources must not leave the panel filtered on nothing.
    LaunchedEffect(categories) {
        if (category != null && category !in categories) category = null
    }
    val inCategory = remember(feedState.items, sources, category) {
        if (category == null) {
            feedState.items
        } else {
            val ids = sources
                .filter { feed -> feed.folder?.trim() == category }
                .map { feed -> feed.id }
                .toSet()
            feedState.items.filter { item -> item.sourceId in ids }
        }
    }
    val unreadCount = remember(inCategory, read) {
        inCategory.count { it.id !in read }
    }
    val starredCount = remember(inCategory, starred) {
        inCategory.count { it.id in starred }
    }
    val visible = remember(inCategory, filter, read, starred) {
        when (filter) {
            FeedFilter.ALL -> inCategory
            FeedFilter.UNREAD -> inCategory.filter { it.id !in read }
            FeedFilter.STARRED -> inCategory.filter { it.id in starred }
        }
    }

    val corner = rememberSheetCorner()
    Box(modifier.fillMaxSize().sheetBackdrop(MaterialTheme.colorScheme.surfaceDim, fraction)) {
        // A full page rather than a side panel, rounded on the edge that faces the home screen. It
        // always comes in from the left, whichever way the language reads.
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = -size.width * (1f - fraction().coerceIn(0f, 1f))
                },
            shape = AbsoluteRoundedCornerShape(topRight = corner, bottomRight = corner),
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Column(Modifier.fillMaxSize()) {
                TopAppBar(
                    title = { Text(stringResource(R.string.settings_feed)) },
                    actions = {
                        if (feedState.loading) {
                            LoadingIndicator(Modifier.size(20.dp))
                            Spacer(Modifier.width(16.dp))
                        } else {
                            IconButton(onClick = onRefresh) {
                                Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.feed_refresh))
                            }
                        }
                        IconButton(onClick = onManageSources) {
                            Icon(Icons.Rounded.Settings, contentDescription = stringResource(R.string.settings_sources))
                        }
                    },
                )

                PullToRefreshBox(
                    feedState.loading,
                    onRefresh = onRefresh,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    val now = rememberFeedClock(feedState.lastRefreshedAt)
                    val today = dayOf(now, ZoneId.systemDefault())
                    val rows = remember(visible, today) { buildFeedRows(context, visible, today) }

                    val listState = rememberLazyListState()
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = PageGutter,
                            end = PageGutter,
                            top = 4.dp,
                            bottom = bottomInset + 28.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        if (widgetFirst) {
                            item {
                                Column(Modifier.padding(vertical = 6.dp)) { widgetSlot() }
                            }
                        }

                        item {
                            Column(Modifier.padding(vertical = 6.dp)) {
                                AgendaCard(
                                    agenda = agenda,
                                    hasCalendar = hasCalendar,
                                    onGrantCalendar = onGrantCalendar,
                                )
                            }
                        }

                        if (!widgetFirst) {
                            item {
                                Column(Modifier.padding(vertical = 6.dp)) { widgetSlot() }
                            }
                        }

                        item {
                            FeedFilters(
                                filter = filter,
                                unread = unreadCount,
                                starred = starredCount,
                                onChange = { filter = it },
                            ) {
                                if (categories.isNotEmpty()) {
                                    FeedCategoryPicker(
                                        categories = categories,
                                        selected = category,
                                        onChange = { category = it },
                                    )
                                }
                            }
                        }

                        if (visible.isEmpty() && !feedState.loading) {
                            item {
                                EmptyState(
                                    icon = Icons.Rounded.RssFeed,
                                    title = when {
                                        category != null -> stringResource(R.string.feed_empty_category, category.orEmpty())
                                        filter == FeedFilter.STARRED -> stringResource(R.string.feed_empty_starred)
                                        filter == FeedFilter.UNREAD -> stringResource(R.string.feed_empty_unread)
                                        else -> stringResource(R.string.feed_empty)
                                    },
                                    body = when {
                                        category != null -> stringResource(R.string.feed_empty_category_body)
                                        filter == FeedFilter.STARRED -> stringResource(R.string.feed_empty_starred_body)
                                        filter == FeedFilter.UNREAD -> stringResource(R.string.feed_empty_unread_body)
                                        sources.isEmpty() -> stringResource(R.string.feed_empty_no_sources_body)
                                        else -> stringResource(R.string.feed_empty_body)
                                    },
                                    action = if (
                                        category == null && filter == FeedFilter.ALL &&
                                        sources.isEmpty()
                                    ) {
                                        { TextButton(onClick = onManageSources) { Text(stringResource(R.string.feed_manage_sources)) } }
                                    } else {
                                        null
                                    },
                                )
                            }
                        }

                        // Keys keep each story's place (and its picture) when the list refreshes.
                        items(
                            rows,
                            key = { row ->
                                when (row) {
                                    is FeedRow.Day -> "day:${row.label}"
                                    is FeedRow.Article -> "story:${row.item.id}"
                                }
                            },
                            contentType = { row -> if (row is FeedRow.Day) 0 else 1 },
                        ) { row ->
                            when (row) {
                                is FeedRow.Day -> Text(
                                    text = row.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 16.dp, bottom = 6.dp),
                                )
                                is FeedRow.Article -> FeedArticleRow(
                                    item = row.item,
                                    now = now,
                                    shape = segmentShape(row.index, row.total),
                                    read = row.item.id in read,
                                    starred = row.item.id in starred,
                                    largeImages = largeImages,
                                    onOpen = {
                                        onSetRead(row.item.id, true)
                                        onOpenArticle(row.item)
                                    },
                                    onActions = { actionsFor = row.item },
                                )
                            }
                        }

                        if (feedState.errors.isNotEmpty()) {
                            item {
                                Column(Modifier.padding(top = 10.dp)) {
                                    FeedErrors(feedState.errors, sources, onManageSources)
                                }
                            }
                        }
                    }
                    BackToTopButton(
                        position = {
                            listState.firstVisibleItemIndex * LIST_ITEM_STEP + listState.firstVisibleItemScrollOffset
                        },
                        onTop = {
                            // From far down, jump most of the way first so it doesn't take ages.
                            if (listState.firstVisibleItemIndex > 12) listState.scrollToItem(6)
                            listState.animateScrollToItem(0)
                        },
                        modifier = Modifier.align(Alignment.BottomEnd),
                    )
                }
            }
            article?.invoke()
        }
    }

    actionsFor?.let { item ->
        ArticleActionsSheet(
            item = item,
            starred = item.id in starred,
            read = item.id in read,
            speaking = speaker.speaking,
            onStar = {
                onSetStar(item.id, item.id !in starred)
                actionsFor = null
            },
            onRead = {
                onSetRead(item.id, item.id !in read)
                actionsFor = null
            },
            onShare = {
                item.link?.let { link -> shareLink(context, item.title, link) }
                actionsFor = null
            },
            onListen = {
                if (speaker.speaking) {
                    speaker.stop()
                } else {
                    speaker.speak(listenText(context, item))
                }
                actionsFor = null
            },
            onOpen = {
                onSetRead(item.id, true)
                item.link?.let(onOpenLink)
                actionsFor = null
            },
            onDismiss = { actionsFor = null },
        )
    }
}

/**
 * The feed's categories, one menu entry per source folder, with *All feeds* to clear the choice.
 * A dropdown rather than a row of chips: the list of folders can be long. It shares the filter
 * row, so it is sized to sit level with the chips.
 */
@Composable
private fun FeedCategoryPicker(
    categories: List<String>,
    selected: String?,
    onChange: (String?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.height(32.dp),
            contentPadding = PaddingValues(start = 12.dp, end = 6.dp),
        ) {
            Text(selected ?: stringResource(R.string.feed_all_feeds))
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Rounded.ArrowDropDown, contentDescription = stringResource(R.string.feed_choose_category))
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.feed_all_feeds)) },
                onClick = {
                    expanded = false
                    onChange(null)
                },
                trailingIcon = {
                    if (selected == null) Icon(Icons.Rounded.Check, contentDescription = null)
                },
            )
            categories.forEach { name ->
                DropdownMenuItem(
                    text = { Text(name) },
                    onClick = {
                        expanded = false
                        onChange(name)
                    },
                    trailingIcon = {
                        if (selected == name) Icon(Icons.Rounded.Check, contentDescription = null)
                    },
                )
            }
        }
    }
}

@Composable
private fun FeedFilters(
    filter: FeedFilter,
    unread: Int,
    starred: Int,
    onChange: (FeedFilter) -> Unit,
    categoryPicker: @Composable () -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
            // The chips and the category pill share one line; on a narrow phone they scroll.
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FeedFilter.entries.forEach { option ->
            FilterChip(
                selected = filter == option,
                onClick = { onChange(option) },
                label = {
                    Text(
                        when (option) {
                            FeedFilter.ALL -> stringResource(R.string.feed_filter_all)
                            FeedFilter.UNREAD -> if (unread == 0) {
                                stringResource(R.string.feed_filter_unread)
                            } else {
                                stringResource(R.string.feed_filter_unread_count, unread)
                            }
                            FeedFilter.STARRED -> if (starred == 0) {
                                stringResource(R.string.feed_filter_starred)
                            } else {
                                stringResource(R.string.feed_filter_starred_count, starred)
                            }
                        },
                    )
                },
            )
        }
        categoryPicker()
    }
}

@Composable
private fun AgendaCard(
    agenda: List<AgendaItem>,
    hasCalendar: Boolean,
    onGrantCalendar: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceBright,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.coming_up),
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.weight(1f))
                Icon(
                    imageVector = Icons.Rounded.Event,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(10.dp))

            if (agenda.isEmpty()) {
                Text(
                    text = stringResource(if (hasCalendar) R.string.coming_up_clear else R.string.coming_up_connect_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                agenda.forEachIndexed { index, item ->
                    if (index > 0) {
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 10.dp),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                    AgendaRow(item)
                }
            }
            // Also under an alarm, which shows without the calendar.
            if (!hasCalendar) {
                TextButton(
                    onClick = onGrantCalendar,
                    contentPadding = PaddingValues(horizontal = 4.dp),
                ) {
                    Text(stringResource(R.string.coming_up_connect))
                }
            }
        }
    }
}

@Composable
private fun AgendaRow(item: AgendaItem) {
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = if (item.kind == AgendaKind.ALARM) Icons.Rounded.Alarm else Icons.Rounded.Event,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            item.detail?.let { detail ->
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (item.kind == AgendaKind.ALARM) {
                Text(
                    text = formatCountdown(LocalContext.current, item.startMillis),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = formatAgendaTime(context, item.startMillis, item.allDay),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            formatAgendaDay(context, item.startMillis)?.let { day ->
                Text(
                    text = day,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FeedArticleRow(
    item: FeedItem,
    now: Long,
    shape: Shape,
    read: Boolean,
    starred: Boolean,
    largeImages: Boolean,
    onOpen: () -> Unit,
    onActions: () -> Unit,
) {
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceBright,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = onOpen, onLongClick = onActions)
                .padding(14.dp),
        ) {
            if (largeImages && item.imageUrl != null) {
                FeedImage(
                    url = item.imageUrl,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .clip(RoundedCornerShape(16.dp)),
                )
                Spacer(Modifier.height(10.dp))
            }

            Row {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!read) {
                            Box(
                                Modifier
                                    .size(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(MaterialTheme.colorScheme.primary),
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            text = item.sourceName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (item.publishedAt != null) {
                            Text(
                                text = "  ·  " + formatRelative(LocalContext.current, item.publishedAt, now),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (starred) {
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                Icons.Rounded.Star,
                                contentDescription = stringResource(R.string.feed_filter_starred),
                                modifier = Modifier.size(13.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (read) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    item.summary?.let { summary ->
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (!largeImages && item.imageUrl != null) {
                    Spacer(Modifier.width(12.dp))
                    FeedImage(
                        url = item.imageUrl,
                        tile = ThumbnailSize,
                        modifier = Modifier
                            .size(ThumbnailSize)
                            .clip(RoundedCornerShape(14.dp)),
                    )
                }
            }
        }
    }
}

@Composable
private fun FeedImage(
    url: String?,
    modifier: Modifier,
    /** Its size when it is a small square; a wide picture leaves this out. */
    tile: Dp = 0.dp,
) {
    val tilePx = with(LocalDensity.current) { tile.roundToPx() }
    var bitmap by remember(url) { mutableStateOf<ImageBitmap?>(RemoteImages.cached(url, tilePx)) }
    LaunchedEffect(url) {
        if (bitmap == null) bitmap = RemoteImages.load(url, tilePx)
    }
    // The space is held from the start and the picture fades into it, so text beside or under a
    // picture never jumps when it arrives. A picture already in memory shows at once.
    val alreadyLoaded = remember(url) { bitmap != null }
    val shown by animateFloatAsState(
        targetValue = if (bitmap != null) 1f else 0f,
        animationSpec = if (alreadyLoaded) snap() else tween(220),
        label = "feedImage",
    )
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        bitmap?.let { image ->
            Image(
                bitmap = image,
                contentDescription = null,
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer { alpha = shown },
                contentScale = ContentScale.Crop,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ArticleActionsSheet(
    item: FeedItem,
    starred: Boolean,
    read: Boolean,
    speaking: Boolean,
    onStar: () -> Unit,
    onRead: () -> Unit,
    onShare: () -> Unit,
    onListen: () -> Unit,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 12.dp, end = 12.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.sourceName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            ActionRow(
                icon = if (starred) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                label = stringResource(if (starred) R.string.unstar else R.string.star),
                tint = if (starred) MaterialTheme.colorScheme.primary else Color.Unspecified,
                onClick = onStar,
            )
            ActionRow(
                icon = Icons.Rounded.CheckCircle,
                label = stringResource(if (read) R.string.mark_unread else R.string.mark_read),
                onClick = onRead,
            )
            ActionRow(
                icon = if (speaking) Icons.Rounded.Stop else Icons.Rounded.RecordVoiceOver,
                label = stringResource(if (speaking) R.string.stop_reading else R.string.listen),
                onClick = onListen,
            )
            ActionRow(
                icon = Icons.Rounded.Share,
                label = stringResource(R.string.share),
                enabled = item.link != null,
                onClick = onShare,
            )
            if (item.link != null) {
                ActionRow(
                    icon = Icons.AutoMirrored.Rounded.OpenInNew,
                    label = stringResource(R.string.open_in_browser),
                    onClick = onOpen,
                )
            }
        }
    }
}

@Composable
private fun ActionRow(
    icon: ImageVector,
    label: String,
    tint: Color = Color.Unspecified,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val color = if (enabled) {
        if (tint == Color.Unspecified) MaterialTheme.colorScheme.onSurface else tint
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = color)
        Spacer(Modifier.width(14.dp))
        Text(text = label, style = MaterialTheme.typography.titleMedium, color = color)
    }
}

private fun listenText(context: Context, item: FeedItem): String = buildString {
    append(item.title)
    append(". ")
    item.summary?.let { summary ->
        append(summary)
        append(' ')
    }
    append(context.getString(R.string.feed_listen_from, item.sourceName))
}

@Composable
private fun FeedErrors(errors: Map<String, String>, sources: List<FeedSource>, onManageSources: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(
                text = stringResource(R.string.feed_errors),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.height(4.dp))
            errors.entries.take(3).forEach { (id, message) ->
                val name = sources.firstOrNull { it.id == id }?.name
                Text(
                    text = if (name == null) message else stringResource(R.string.feed_error_line, name, message),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onManageSources, contentPadding = PaddingValues(horizontal = 4.dp)) {
                Text(stringResource(R.string.feed_manage_sources))
            }
        }
    }
}

private sealed interface FeedRow {
    data class Day(val label: String) : FeedRow
    data class Article(val item: FeedItem, val index: Int, val total: Int) : FeedRow
}

/** Groups articles under day headers, newest first, and numbers them for the segmented shapes. */
private fun buildFeedRows(context: Context, items: List<FeedItem>, today: LocalDate): List<FeedRow> {
    val rows = ArrayList<FeedRow>(items.size + 8)
    storiesByDay(items, ZoneId.systemDefault()).forEach { (day, stories) ->
        // Written out once for each day: with a thousand stories, once for each of them takes a while.
        rows += FeedRow.Day(day?.let { formatDayHeader(context, it, today) } ?: context.getString(R.string.earlier))
        stories.forEach { (index, item) -> rows += FeedRow.Article(item = item, index = index, total = items.size) }
    }
    return rows
}

/**
 * The time the list goes by, for its day headings and how old each story is. It is read again after a
 * refresh, when Vela comes back into view and as a new day begins, so an open feed doesn't go on
 * calling yesterday "Today".
 */
@Composable
private fun rememberFeedClock(refreshedAt: Long): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(refreshedAt) { now = System.currentTimeMillis() }
    LifecycleResumeEffect(Unit) {
        now = System.currentTimeMillis()
        onPauseOrDispose { }
    }
    LaunchedEffect(now) {
        val zone = ZoneId.systemDefault()
        val midnight = dayOf(now, zone).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        delay((midnight - System.currentTimeMillis()).coerceAtLeast(1_000))
        now = System.currentTimeMillis()
    }
    return now
}
