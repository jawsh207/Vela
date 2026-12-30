/**
 * Hosts the widget the user picked for the top of the feed. Widgets are real remote views, so this
 * is an AppWidgetHostView embedded in Compose rather than anything reimplemented.
 */
package app.vela.launcher.ui

import android.util.SizeF
import androidx.compose.ui.res.stringResource
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.os.Bundle
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RemoteViews
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.toSize
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.drawable.toBitmap
import app.vela.launcher.R
import kotlin.math.roundToInt

/** The widget at the top of the feed, with its resize handle, or an invitation to pick one. */
@Composable
fun WidgetSlot(
    host: VelaWidgetHost,
    manager: AppWidgetManager,
    widgetId: Int,
    error: String?,
    heightDp: Int,
    onHeightChange: (Int) -> Unit,
    onPick: () -> Unit,
    onClear: () -> Unit,
) {
    val context = LocalContext.current
    val hosted = rememberHostedWidget(host, manager, widgetId)
    val info = hosted.info

    if (info == null) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 112.dp)
                .clickable(onClick = onPick),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceBright,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Widgets,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.feed_widget_pick),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                Text(
                    text = error ?: stringResource(R.string.feed_widget_pick_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        return
    }

    // Loom's resize rules: the widget's own height until the handle is used, never shorter than
    // 48dp, never taller than 70% of the screen. Android gives the widget's own height in pixels.
    val density = LocalDensity.current
    val screenHeightDp = LocalConfiguration.current.screenHeightDp.toFloat()
    val maxHeight = (screenHeightDp * 0.7f).coerceAtLeast(MIN_WIDGET_HEIGHT_DP)
    val naturalHeight = maxOf(96f, info.minHeight / density.density)
    var liveHeight by remember(widgetId) {
        mutableFloatStateOf(
            (if (heightDp > 0) heightDp.toFloat() else naturalHeight)
                .coerceIn(MIN_WIDGET_HEIGHT_DP, maxHeight),
        )
    }
    val fallbackLabel = stringResource(R.string.widget)
    val label = remember(info) {
        runCatching { info.loadLabel(context.packageManager).toString() }.getOrDefault(fallbackLabel)
    }

    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label.uppercase(),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            IconButton(onClick = onPick, modifier = Modifier.size(30.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Widgets,
                    contentDescription = stringResource(R.string.feed_widget_change),
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onClear, modifier = Modifier.size(30.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.remove_widget),
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(liveHeight.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceBright,
        ) {
            val view = hosted.view
            if (view == null) {
                WidgetUnavailable()
            } else {
                key(view) {
                    AndroidView(
                        modifier = Modifier.fillMaxWidth(),
                        factory = {
                            view.apply {
                                inFeed = true
                                setPadding(0, 0, 0, 0)
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.WRAP_CONTENT,
                                )
                            }
                        },
                        update = { it.reportSizeToProvider() },
                    )
                }
            }
        }

        // The handle under the widget, as in Loom: drag up or down to change its height.
        Row(
            Modifier
                .fillMaxWidth()
                .height(26.dp)
                .pointerInput(widgetId) {
                    detectVerticalDragGestures(
                        onDragEnd = { onHeightChange(liveHeight.roundToInt()) },
                    ) { change, dragAmount ->
                        change.consume()
                        liveHeight = (liveHeight + dragAmount / density.density)
                            .coerceIn(MIN_WIDGET_HEIGHT_DP, maxHeight)
                    }
                },
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .width(44.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)),
            )
        }
    }
}

/**
 * Tells the provider how much room it was given, so it lays itself out for that size instead of
 * drawing at its minimum and leaving the rest of the cell empty.
 */
private fun AppWidgetHostView.reportSizeToProvider() {
    post {
        val density = resources.displayMetrics.density
        val widthDp = (width / density).toInt()
        val heightDp = (height / density).toInt()
        if (widthDp <= 0 || heightDp <= 0) return@post
        val reported = getTag(R.id.widget_reported_size) as? Pair<*, *>
        if (reported?.first == widthDp && reported.second == heightDp) return@post
        setTag(R.id.widget_reported_size, widthDp to heightDp)
        // Straight to Android rather than through the view, which would take off the padding Android
        // gives widgets by itself. Vela takes that padding away, so the widget has the whole space.
        val size = SizeF(width / density, height / density)
        val widgets = AppWidgetManager.getInstance(context)
        runCatching {
            val told = widgets.getAppWidgetOptions(appWidgetId)
                .getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java)
            // Its app is woken by this, so not for what it knows already.
            if (told == listOf(size)) return@post
            widgets.updateAppWidgetOptions(
                appWidgetId,
                Bundle().apply {
                    putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, widthDp)
                    putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, widthDp)
                    putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, heightDp)
                    putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, heightDp)
                    putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, arrayListOf(size))
                },
            )
        }
    }
}

private const val MIN_WIDGET_HEIGHT_DP = 48f

/**
 * A widget placed on the desktop grid. The launcher owns the touch surface above it (see
 * HomeGrid), so this only hosts the remote views inside the tile's rounded surface.
 */
@Composable
fun HomeWidgetView(
    host: VelaWidgetHost,
    manager: AppWidgetManager,
    widgetId: Int,
) {
    val view = rememberHostedWidget(host, manager, widgetId).view

    // No card behind a desktop widget: its provider draws its own background, and the grid only
    // decides how many cells it may use — the way Loom hosts widgets on the workspace.
    Box(Modifier.fillMaxSize()) {
        if (view == null) {
            WidgetUnavailable()
        } else {
            key(view) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = {
                        view.apply {
                            setPadding(0, 0, 0, 0)
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                            // Tell the provider how much room its cell actually has, so a
                            // widget that draws at its minimum size grows to fill it.
                            addOnLayoutChangeListener { laidOut, _, _, _, _, _, _, _, _ ->
                                if (laidOut.paddingLeft != 0 || laidOut.paddingTop != 0 ||
                                    laidOut.paddingRight != 0 || laidOut.paddingBottom != 0
                                ) {
                                    laidOut.setPadding(0, 0, 0, 0)
                                }
                                reportSizeToProvider()
                            }
                            post { reportSizeToProvider() }
                        }
                    },
                    update = { it.reportSizeToProvider() },
                )
            }
        }
    }
}

/** Stands in for a widget that can't be shown right now. */
@Composable
private fun WidgetUnavailable() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = stringResource(R.string.widget_unavailable),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** A widget being carried out of the picker, and a picture of its preview to draw under the finger. */
class CarriedWidget(val info: AppWidgetProviderInfo, val picture: GraphicsLayer, val size: Size)

/** What the picker tells the screen while a widget is carried out of it; positions are in window coordinates. */
class WidgetCarryEvents(
    val onPickUp: (widget: CarriedWidget, finger: Offset) -> Unit,
    val onCarry: (finger: Offset) -> Unit,
    val onLetGo: () -> Unit,
)

/** One app's widgets, listed together under the app's name. */
private class WidgetGroup(
    val packageName: String,
    val appLabel: String,
    val widgets: List<AppWidgetProviderInfo>,
)

/**
 * Lists every installed widget the way Loom's picker does: apps in alphabetical order, each with
 * its own widgets. The page is full screen so each preview is drawn at the widget's own proportion
 * and at a size worth looking at, rather than squeezed into a sheet row.
 */
@Composable
fun WidgetPickerScreen(
    manager: AppWidgetManager,
    hasWidget: Boolean,
    /** Bumped when the installed apps change, so a new app's widgets are listed right away. */
    revision: Int,
    subtitle: String,
    onSelect: (AppWidgetProviderInfo) -> Unit,
    /** Set when a widget can be held and dragged out; the picker must stay, unseen, until it is let go. */
    carry: WidgetCarryEvents?,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val groups = remember(manager, revision) {
        val pm = context.packageManager
        runCatching { manager.installedProviders }.getOrElse { emptyList() }
            .groupBy { it.provider.packageName }
            .map { (packageName, widgets) ->
                val appLabel = runCatching {
                    pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
                }.getOrDefault(packageName)
                WidgetGroup(
                    packageName = packageName,
                    appLabel = appLabel,
                    widgets = widgets.sortedBy { widgetLabel(it, context).lowercase() },
                )
            }
            .sortedBy { it.appLabel.lowercase() }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        Column(Modifier.fillMaxSize()) {
            BackTopBar(title = stringResource(R.string.widget_picker_title), onBack = onDismiss)
            Text(
                text = subtitle,
                modifier = Modifier.padding(horizontal = PageGutter + 16.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (groups.isEmpty()) {
                Text(
                    text = stringResource(R.string.widget_picker_none),
                    modifier = Modifier.padding(PageGutter),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(
                        start = PageGutter,
                        end = PageGutter,
                        top = 6.dp,
                        bottom = 24.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    items(groups, key = { it.packageName }) { group ->
                        WidgetGroupHeader(group = group, onSelect = onSelect, carry = carry)
                    }
                }
            }

            if (hasWidget) {
                TextButton(
                    onClick = onRemove,
                    modifier = Modifier.padding(horizontal = PageGutter),
                ) {
                    Text(stringResource(R.string.widget_picker_remove), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun WidgetGroupHeader(
    group: WidgetGroup,
    onSelect: (AppWidgetProviderInfo) -> Unit,
    carry: WidgetCarryEvents?,
) {
    val context = LocalContext.current
    val appIcon = remember(group.packageName) {
        runCatching {
            context.packageManager.getApplicationIcon(group.packageName)
                .toBitmap(64, 64).asImageBitmap()
        }.getOrNull()
    }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (appIcon != null) {
                Image(
                    bitmap = appIcon,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(10.dp))
            }
            Text(
                text = group.appLabel,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(8.dp))
        group.widgets.chunked(2).forEach { row ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                row.forEach { provider ->
                    WidgetPreviewCard(
                        provider = provider,
                        onSelect = onSelect,
                        carry = carry,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun WidgetPreviewCard(
    provider: AppWidgetProviderInfo,
    onSelect: (AppWidgetProviderInfo) -> Unit,
    carry: WidgetCarryEvents?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val label = remember(provider) { widgetLabel(provider, context) }
    // The provider's own minimum size sets the preview's proportion, so a wide widget gets a wide
    // card and a square one a square card, at whatever size the two-column page gives it.
    val aspect = remember(provider) {
        val minWidth = provider.minWidth.coerceAtLeast(1).toFloat()
        val minHeight = provider.minHeight.coerceAtLeast(1).toFloat()
        (minWidth / minHeight).coerceIn(0.7f, 2.2f)
    }
    val picture = rememberGraphicsLayer()
    var previewSize by remember { mutableStateOf(Size.Zero) }
    var corner by remember { mutableStateOf(Offset.Zero) }
    // Recorded only once it is picked up: from then on the picture is what is drawn here too.
    var pickedUp by remember { mutableStateOf(false) }
    // The preview is a picture here, not a working widget: this lies over it and takes every touch.
    val touches = if (carry == null) {
        Modifier.clickable { onSelect(provider) }
    } else {
        Modifier
            .semantics(mergeDescendants = true) {
                contentDescription = label
                role = Role.Button
                onClick {
                    onSelect(provider)
                    true
                }
            }
            .pickUpGestures(
                key = provider.provider,
                onTap = { onSelect(provider) },
                onPickUp = { at ->
                    pickedUp = true
                    carry.onPickUp(CarriedWidget(provider, picture, previewSize), corner + at)
                },
                onCarry = { at -> carry.onCarry(corner + at) },
                onLetGo = {
                    pickedUp = false
                    carry.onLetGo()
                },
            )
    }
    Box(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .onGloballyPositioned { corner = it.positionInRoot() },
    ) {
        Column(Modifier.padding(bottom = 2.dp)) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(aspect)
                    .onSizeChanged { previewSize = it.toSize() }
                    .drawWithContent {
                        if (pickedUp) {
                            picture.record { this@drawWithContent.drawContent() }
                            drawLayer(picture)
                        } else {
                            drawContent()
                        }
                    },
                shape = RoundedCornerShape(16.dp),
                color = searchBarColor(),
            ) {
                WidgetPreview(
                    provider = provider,
                    modifier = Modifier.fillMaxSize().padding(8.dp),
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = label,
                modifier = Modifier.padding(horizontal = 4.dp),
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(Modifier.matchParentSize().then(touches))
    }
}

/**
 * The preview a provider publishes: its remote-views layout when it has one, otherwise its preview
 * image, otherwise the app's icon. A provider without a layout is never hosted just for a preview.
 */
@Composable
private fun WidgetPreview(provider: AppWidgetProviderInfo, modifier: Modifier) {
    val context = LocalContext.current
    if (provider.previewLayout != 0) {
        AndroidView(
            modifier = modifier,
            factory = { ctx ->
                FrameLayout(ctx).apply {
                    val applied = runCatching {
                        RemoteViews(provider.provider.packageName, provider.previewLayout)
                            .apply(ctx, this)
                    }.getOrNull()
                    if (applied != null) {
                        addView(applied)
                    } else {
                        runCatching {
                            ctx.packageManager.getApplicationIcon(provider.provider.packageName)
                        }.getOrNull()?.let { icon ->
                            addView(
                                ImageView(ctx).apply {
                                    setImageDrawable(icon)
                                    scaleType = ImageView.ScaleType.CENTER_INSIDE
                                },
                            )
                        }
                    }
                }
            },
        )
        return
    }

    if (provider.previewImage != 0) {
        val preview = remember(provider) {
            runCatching {
                // The picture is the widget's app's, so it is that app Android has to ask for it.
                provider.loadPreviewImage(context, context.resources.displayMetrics.densityDpi)
                    ?.toBitmap()
                    ?.asImageBitmap()
            }.getOrNull()
        }
        if (preview != null) {
            Image(
                bitmap = preview,
                contentDescription = null,
                modifier = modifier,
                contentScale = ContentScale.Fit,
            )
            return
        }
    }

    val icon = remember(provider) {
        runCatching {
            context.packageManager.getApplicationIcon(provider.provider.packageName)
                .toBitmap(96, 96).asImageBitmap()
        }.getOrNull()
    }
    if (icon != null) {
        Image(
            bitmap = icon,
            contentDescription = null,
            modifier = modifier,
            contentScale = ContentScale.Fit,
        )
    }
}

private fun widgetLabel(provider: AppWidgetProviderInfo, context: android.content.Context): String =
    runCatching { provider.loadLabel(context.packageManager).toString() }
        .getOrDefault(provider.provider.packageName)
