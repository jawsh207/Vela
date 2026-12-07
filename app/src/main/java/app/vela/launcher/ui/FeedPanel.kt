/*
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

import android.content.Context
import android.content.Intent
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.vela.launcher.data.AgendaItem
import app.vela.launcher.data.AgendaKind
import app.vela.launcher.data.FeedItem
import app.vela.launcher.data.FeedSource
import app.vela.launcher.data.FeedState
import app.vela.launcher.util.RemoteImages
import app.vela.launcher.util.Speaker
import app.vela.launcher.util.formatAgendaTime
import app.vela.launcher.util.formatCountdown
import app.vela.launcher.util.formatDayHeader
import app.vela.launcher.util.formatRelative

private enum class FeedFilter(val title: String) {
    ALL("All"),
    UNREAD("Unread"),
    STARRED("Starred"),
}

@Composable
fun FeedPanel(
    fraction: Float,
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
) {
    if (fraction <= 0.002f) return

    val bottomInset = WindowInsets.systemBars.asPaddingValues().calculateBottomPadding()
    val context = LocalContext.current
    val speaker = remember { Speaker(context) }
    DisposableEffect(speaker) { onDispose { speaker.shutdown() } }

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

    Box(modifier.fillMaxSize()) {
        // A full page rather than a side panel: it slides in over the wallpaper and covers it.
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = -size.width * (1f - fraction.coerceIn(0f, 1f))
                },
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Column(Modifier.fillMaxSize()) {
                TopAppBar(
                    title = { Text("Feed") },
                    actions = {
                        if (feedState.loading) {
                            LoadingIndicator(Modifier.size(20.dp))
                            Spacer(Modifier.width(16.dp))
                        } else {
                            IconButton(onClick = onRefresh) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh feed")
                            }
                        }
                        IconButton(onClick = onManageSources) {
                            Icon(Icons.Rounded.Settings, contentDescription = "Feed settings")
                        }
                    },
                )

                PullToRefreshBox(
                    feedState.loading,
                    onRefresh = onRefresh,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    val now = remember(feedState.lastRefreshedAt) { System.currentTimeMillis() }
                    val rows = remember(visible) { buildFeedRows(visible) }

                    LazyColumn(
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
                                        category != null -> "Nothing in $category"
                                        filter == FeedFilter.STARRED -> "Nothing starred"
                                        filter == FeedFilter.UNREAD -> "Nothing unread"
                                        else -> "No stories yet"
                                    },
                                    body = when {
                                        category != null ->
                                            "No stories from this category yet. Pick All feeds to " +
                                                "see every source."
                                        filter == FeedFilter.STARRED ->
                                            "Star an article from its menu and it waits here."
                                        filter == FeedFilter.UNREAD ->
                                            "You are all caught up."
                                        sources.isEmpty() ->
                                            "Add a few sources and the newest posts will land here."
                                        else ->
                                            "Pull to refresh, or check that your sources are reachable."
                                    },
                                    action = if (
                                        category == null && filter == FeedFilter.ALL &&
                                        sources.isEmpty()
                                    ) {
                                        { TextButton(onClick = onManageSources) { Text("Manage sources") } }
                                    } else {
                                        null
                                    },
                                )
                            }
                        }

                        items(rows) { row ->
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
                                    FeedErrors(feedState.errors, onManageSources)
                                }
                            }
                        }
                    }
                }
            }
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
                shareArticle(context, item)
                actionsFor = null
            },
            onListen = {
                if (speaker.speaking) {
                    speaker.stop()
                } else {
                    speaker.speak(listenText(item))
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
            Text(selected ?: "All feeds")
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Rounded.ArrowDropDown, contentDescription = "Choose a feed category")
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            DropdownMenuItem(
                text = { Text("All feeds") },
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
                            FeedFilter.ALL -> "All"
                            FeedFilter.UNREAD -> if (unread == 0) "Unread" else "Unread $unread"
                            FeedFilter.STARRED ->
                                if (starred == 0) "Starred" else "Starred $starred"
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
                    text = "Up next",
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
                    text = if (hasCalendar) {
                        "The next week is clear."
                    } else {
                        "Connect your calendar to see what's next alongside your next alarm."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!hasCalendar) {
                    TextButton(
                        onClick = onGrantCalendar,
                        contentPadding = PaddingValues(horizontal = 4.dp),
                    ) {
                        Text("Connect calendar")
                    }
                }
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
                    text = formatCountdown(item.startMillis),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            text = formatAgendaTime(context, item.startMillis, item.allDay),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
                                text = "  ·  " + formatRelative(item.publishedAt, now),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (starred) {
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                Icons.Rounded.Star,
                                contentDescription = "Starred",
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
                        modifier = Modifier
                            .size(74.dp)
                            .clip(RoundedCornerShape(14.dp)),
                    )
                }
            }
        }
    }
}

@Composable
private fun FeedImage(url: String?, modifier: Modifier) {
    var bitmap by remember(url) { mutableStateOf<ImageBitmap?>(RemoteImages.cached(url)) }
    LaunchedEffect(url) {
        if (bitmap == null) bitmap = RemoteImages.load(url)
    }
    val image = bitmap ?: return
    Image(
        bitmap = image,
        contentDescription = null,
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentScale = ContentScale.Crop,
    )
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
                label = if (starred) "Remove star" else "Star article",
                tint = if (starred) MaterialTheme.colorScheme.primary else Color.Unspecified,
                onClick = onStar,
            )
            ActionRow(
                icon = Icons.Rounded.CheckCircle,
                label = if (read) "Mark as unread" else "Mark as read",
                onClick = onRead,
            )
            ActionRow(
                icon = if (speaking) Icons.Rounded.Stop else Icons.Rounded.RecordVoiceOver,
                label = if (speaking) "Stop reading" else "Listen",
                onClick = onListen,
            )
            ActionRow(
                icon = Icons.Rounded.Share,
                label = "Share link",
                enabled = item.link != null,
                onClick = onShare,
            )
            if (item.link != null) {
                ActionRow(
                    icon = Icons.AutoMirrored.Rounded.OpenInNew,
                    label = "Open in browser",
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

private fun listenText(item: FeedItem): String = buildString {
    append(item.title)
    append(". ")
    item.summary?.let { summary ->
        append(summary)
        append(' ')
    }
    append("From ${item.sourceName}.")
}

private fun shareArticle(context: Context, item: FeedItem) {
    val link = item.link ?: return
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, item.title)
        putExtra(Intent.EXTRA_TEXT, link)
    }
    runCatching { context.startActivity(Intent.createChooser(intent, "Share article")) }
}

@Composable
private fun FeedErrors(errors: Map<String, String>, onManageSources: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(
                text = "Some sources did not load",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.height(4.dp))
            errors.values.take(3).forEach { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onManageSources, contentPadding = PaddingValues(horizontal = 4.dp)) {
                Text("Manage sources")
            }
        }
    }
}

private sealed interface FeedRow {
    data class Day(val label: String) : FeedRow
    data class Article(val item: FeedItem, val index: Int, val total: Int) : FeedRow
}

/** Groups articles under day headers, newest first, and numbers them for the segmented shapes. */
private fun buildFeedRows(items: List<FeedItem>): List<FeedRow> {
    if (items.isEmpty()) return emptyList()
    val now = System.currentTimeMillis()
    val rows = ArrayList<FeedRow>(items.size + 8)
    var lastLabel: String? = null
    items.forEachIndexed { index, item ->
        val label = item.publishedAt?.let { formatDayHeader(it, now) } ?: "Earlier"
        if (label != lastLabel) {
            rows += FeedRow.Day(label)
            lastLabel = label
        }
        rows += FeedRow.Article(item = item, index = index, total = items.size)
    }
    return rows
}
