/**
 * The pieces shared by every screen, matching Calendar, Contacts, Dialtone and Notes: one page
 * gutter, grouped cards with big outer and small inner corners, rows that give a little under the
 * finger, section headings in the accent colour 32 dp from the edge, the round search bar, the
 * connected tab row and the expressive loading indicator.
 */
package app.vela.launcher.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.vela.launcher.R
import app.vela.launcher.data.AppShortcut

/** Side margin of every page, shared by search bars, cards and lists. */
val PageGutter = 16.dp

/** Space between the rows of a grouped list, as in the rest of the family. */
val SEGMENT_GAP = 2.dp

/** The search bar's fill: white in light mode, a step lighter than the page in dark. */
@Composable
fun searchBarColor(): Color = if (isSystemInDarkTheme()) {
    MaterialTheme.colorScheme.surfaceContainerHighest
} else {
    MaterialTheme.colorScheme.surfaceContainerLowest
}

/**
 * Shrinks the element a little while it's pressed and springs it back with a slight bounce on
 * release, so cards feel like they give under the finger. The same motion as Calendar's.
 */
@Composable
fun Modifier.pressBounce(interaction: InteractionSource, pressedScale: Float = 0.96f): Modifier {
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "press",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** Corner radii for grouped lists, as in Dialtone and Calendar: big outer corners, tight inner ones. */
fun segmentShape(index: Int, count: Int, large: Dp = 24.dp, small: Dp = 6.dp): Shape = when {
    count <= 1 -> RoundedCornerShape(large)
    index == 0 -> RoundedCornerShape(topStart = large, topEnd = large, bottomStart = small, bottomEnd = small)
    index == count - 1 -> RoundedCornerShape(topStart = small, topEnd = small, bottomStart = large, bottomEnd = large)
    else -> RoundedCornerShape(small)
}

/**
 * A section heading in the theme's primary colour, 32 dp from the screen edge to line up with the
 * text in the cards below. Inside something that already keeps 16 dp from the edge, [start] is 16 dp.
 */
@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier, start: Dp = 32.dp) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = start, top = 20.dp, bottom = 8.dp),
    )
}

/** A heading inside a sheet, where the sheet already keeps the margin: [SectionHeader] at 16 dp. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 16.dp, top = 12.dp, bottom = 6.dp),
    )
}

/**
 * A row in a grouped list, the family's ListRow: an optional icon, a title, an optional line under
 * it and an optional control at the end, on the card colour. Tappable as a whole when [onClick] is
 * given, giving a little under the finger.
 */
@Composable
fun ListRow(
    title: String,
    shape: Shape,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    summary: String? = null,
    summaryColor: Color? = null,
    titleColor: Color? = null,
    iconTint: Color? = null,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val content: @Composable () -> Unit = {
        Row(
            Modifier.padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when {
                leading != null -> {
                    leading()
                    Spacer(Modifier.width(16.dp))
                }
                icon != null -> {
                    Icon(icon, null, tint = iconTint ?: scheme.onSurfaceVariant)
                    Spacer(Modifier.width(16.dp))
                }
            }
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = when {
                        !enabled -> scheme.onSurface.copy(alpha = 0.38f)
                        else -> titleColor ?: scheme.onSurface
                    },
                )
                if (summary != null) {
                    Text(
                        summary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = summaryColor ?: scheme.onSurfaceVariant,
                    )
                }
            }
            if (trailing != null) {
                Spacer(Modifier.width(8.dp))
                trailing()
            }
        }
    }
    if (onClick != null) {
        val interaction = remember { MutableInteractionSource() }
        Surface(
            onClick = onClick,
            enabled = enabled,
            shape = shape,
            color = scheme.surfaceBright,
            interactionSource = interaction,
            modifier = modifier.pressBounce(interaction, pressedScale = 0.98f).fillMaxWidth(),
        ) { content() }
    } else {
        Surface(shape = shape, color = scheme.surfaceBright, modifier = modifier.fillMaxWidth()) {
            content()
        }
    }
}

/**
 * Lays [rows] out as one grouped card: each row gets its place's corners and the family's small
 * gap between rows. Each entry draws itself with the shape it is given.
 */
@Composable
fun GroupedRows(
    count: Int,
    modifier: Modifier = Modifier,
    row: @Composable (index: Int, shape: Shape) -> Unit,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(SEGMENT_GAP)) {
        repeat(count) { index -> row(index, segmentShape(index, count)) }
    }
}

/**
 * The top bar of every page that covers the home screen, as in Contacts' and Calendar's settings:
 * back, a title and room for [actions], opaque in the page colour so lists scroll behind it.
 */
@Composable
fun BackTopBar(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    insetStatusBar: Boolean = true,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .then(if (insetStatusBar) Modifier.statusBarsPadding() else Modifier)
            .height(64.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back))
        }
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(start = 8.dp),
        )
        actions()
    }
}

/** A dismissable scrim that scales its darkness with how far a panel has been dragged. */
@Composable
fun Scrim(alpha: Float, onClick: () -> Unit) {
    if (alpha <= 0.01f) return
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.5f * alpha.coerceIn(0f, 1f)))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
    )
}

/**
 * A bottom sheet built from primitives so the launcher depends on nothing experimental. Its rows
 * are grouped cards on the sheet's own colour, like the family's dialogs and sheets.
 */
@Composable
fun BottomSheet(
    title: String,
    subtitle: String? = null,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        Scrim(alpha = 1f, onClick = onDismiss)
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .pointerInput(Unit) { detectTapGestures { } },
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Column(
                Modifier
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(start = PageGutter, end = PageGutter, top = 14.dp, bottom = 16.dp),
            ) {
                Box(
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.outlineVariant),
                )
                Spacer(Modifier.height(18.dp))
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                if (subtitle != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
                Spacer(Modifier.height(16.dp))
                content()
            }
        }
    }
}

/**
 * A connected row of choices: the selected one grows into a pill in the accent colour, the rest sit
 * on surfaceBright. Scrolls sideways when there are more tabs than fit. With [onAdd], a "+" chip
 * closes the row, the way Loom's drawer offers a new tab.
 */
@Composable
fun ConnectedTabs(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onAdd: (() -> Unit)? = null,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(SEGMENT_GAP),
        contentPadding = PaddingValues(horizontal = 2.dp),
    ) {
        itemsIndexed(labels) { index, label ->
            val active = index == selectedIndex
            val corner by animateDpAsState(if (active) 22.dp else 10.dp, label = "tabShape")
            val interaction = remember { MutableInteractionSource() }
            Surface(
                onClick = { onSelect(index) },
                shape = RoundedCornerShape(corner),
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceBright,
                contentColor = if (active) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                interactionSource = interaction,
                modifier = Modifier
                    .pressBounce(interaction)
                    .heightIn(min = 44.dp),
            ) {
                Box(
                    Modifier
                        .height(44.dp)
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (onAdd != null) {
            item {
                val interaction = remember { MutableInteractionSource() }
                Surface(
                    onClick = onAdd,
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceBright,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    interactionSource = interaction,
                    modifier = Modifier.pressBounce(interaction),
                ) {
                    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Add, stringResource(R.string.drawer_new_tab))
                    }
                }
            }
        }
    }
}

/**
 * The round search field used at the top of lists: white in light mode, a step lighter than the
 * page in dark, with no outline. A trailing icon sits at its right edge, as the family's search
 * bars carry their settings gear.
 */
@Composable
fun SearchPill(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    trailingDescription: String? = null,
    onTrailingClick: (() -> Unit)? = null,
) {
    val focus = LocalFocusManager.current
    TextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
        placeholder = {
            Text(
                text = placeholder,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingIcon = icon?.let {
            {
                Icon(
                    imageVector = it,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        trailingIcon = trailingIcon?.let { imageVector ->
            {
                IconButton(onClick = { onTrailingClick?.invoke() }) {
                    Icon(
                        imageVector = imageVector,
                        contentDescription = trailingDescription ?: stringResource(R.string.settings),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        singleLine = true,
        shape = CircleShape,
        textStyle = MaterialTheme.typography.bodyLarge,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = searchBarColor(),
            unfocusedContainerColor = searchBarColor(),
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
            cursorColor = MaterialTheme.colorScheme.primary,
            focusedTextColor = MaterialTheme.colorScheme.onSurface,
            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
        ),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
    )
}

/** The expressive loading indicator, sized for a list. */
@Composable
fun Loading(modifier: Modifier = Modifier.fillMaxWidth()) {
    Box(modifier.padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
        LoadingIndicator(Modifier.size(32.dp))
    }
}

/**
 * An empty or waiting state, as in the family: an icon in a cookie shape, a title and a line of
 * text, with an optional [action] under them.
 */
@Composable
fun EmptyState(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (icon != null) {
            Box(
                Modifier
                    .size(128.dp)
                    .clip(MaterialShapes.Cookie9Sided.toShape())
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    icon,
                    null,
                    Modifier.size(48.dp),
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            Spacer(Modifier.height(24.dp))
        }
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (action != null) {
            Spacer(Modifier.height(24.dp))
            action()
        }
    }
}

/** A row of a grouped card list, in the family's card colour; [ListRow] for the usual layout. */
@Composable
fun SegmentRow(
    shape: Shape,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    if (onClick != null) {
        val interaction = remember { MutableInteractionSource() }
        Surface(
            onClick = onClick,
            shape = shape,
            color = MaterialTheme.colorScheme.surfaceBright,
            contentColor = MaterialTheme.colorScheme.onSurface,
            interactionSource = interaction,
            modifier = Modifier
                .pressBounce(interaction, pressedScale = 0.98f)
                .fillMaxWidth(),
        ) { content() }
    } else {
        Surface(
            shape = shape,
            color = MaterialTheme.colorScheme.surfaceBright,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth(),
        ) { content() }
    }
}

/** A grouped-list row with a leading and trailing slot: [ListRow] with a custom leading element. */
@Composable
fun SegmentListItem(
    shape: Shape,
    headline: String,
    supporting: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    ListRow(
        title = headline,
        shape = shape,
        summary = supporting,
        leading = leading,
        trailing = trailing,
        onClick = onClick,
    )
}

/** The small dot Loom puts on an icon whose app has a notification. */
@Composable
fun NotificationDot(modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(9.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary),
    )
}

/** One of an app's published shortcuts, as a row in a long-press menu's grouped card. */
@Composable
fun ShortcutRow(shortcut: AppShortcut, shape: Shape, onClick: () -> Unit) {
    ListRow(
        title = shortcut.label,
        shape = shape,
        onClick = onClick,
        leading = {
            val icon = shortcut.icon
            if (icon != null) {
                Image(
                    bitmap = icon,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                    contentScale = ContentScale.Fit,
                )
            } else {
                Icon(
                    Icons.Rounded.Bolt,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    )
}
