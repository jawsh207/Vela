/**
 * The classic long-press menu: a small card that opens right beside the icon that was held, the
 * way the platform launcher's (and Loom's) menus do, instead of a sheet from the bottom.
 *
 * The card sits above the finger when there's room and below it otherwise, never off screen, and
 * stays where it opened. An app's own shortcuts ("New message", "New note") come first, then its
 * actions. Any touch outside closes it at once, and picking the icon up to drag it closes it too
 * (the screen does that).
 */
package app.vela.launcher.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import app.vela.launcher.data.AppShortcut
import kotlin.math.roundToInt

/**
 * A menu card next to [anchor], the point that was held, in window pixels. With no anchor it sits
 * in the middle of the screen.
 */
@Composable
fun AnchoredPopup(
    anchor: Offset?,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    // Where the menu opened. Later touches move the screen's idea of "the last touch", and the
    // menu must not follow them.
    val pinned = remember { anchor }
    val grow = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        grow.animateTo(1f, spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow))
    }
    var cardBounds by remember { mutableStateOf(Rect.Zero) }
    val currentDismiss by rememberUpdatedState(onDismiss)

    Box(
        Modifier
            .fillMaxSize()
            // A finger going down anywhere outside the card closes it straight away, whether it
            // then taps, drags or holds; the touch itself goes no further.
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (!cardBounds.contains(down.position)) {
                        down.consume()
                        currentDismiss()
                    }
                }
            },
    ) {
        Layout(
            content = {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .width(260.dp)
                        .onGloballyPositioned { cardBounds = it.boundsInParent() }
                        .graphicsLayer {
                            // Read in the drawing step only, so the opening animation never
                            // re-measures or recomposes the menu.
                            val t = grow.value
                            scaleX = 0.88f + 0.12f * t
                            scaleY = 0.88f + 0.12f * t
                            alpha = t.coerceIn(0f, 1f)
                            transformOrigin = TransformOrigin.Center
                        },
                ) {
                    Column(
                        Modifier
                            .heightIn(max = 520.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 8.dp),
                        content = content,
                    )
                }
            },
        ) { measurables, constraints ->
            val card = measurables.first().measure(Constraints(maxWidth = constraints.maxWidth, maxHeight = constraints.maxHeight))
            val margin = 12.dp.roundToPx()
            // Clear of the finger and the icon under it.
            val gap = 44.dp.roundToPx()
            val point = pinned ?: Offset(constraints.maxWidth / 2f, constraints.maxHeight / 2f)
            val x = (point.x.roundToInt() - card.width / 2)
                .coerceIn(margin, (constraints.maxWidth - card.width - margin).coerceAtLeast(margin))
            val fitsAbove = point.y - gap - card.height >= margin
            val y = if (fitsAbove) {
                point.y.roundToInt() - gap - card.height
            } else {
                (point.y.roundToInt() + gap).coerceAtMost(constraints.maxHeight - card.height - margin)
            }.coerceAtLeast(margin)
            layout(constraints.maxWidth, constraints.maxHeight) { card.place(x, y) }
        }
    }
}

/** One of an app's own shortcuts in the menu, with its icon. */
@Composable
fun PopupShortcut(shortcut: AppShortcut, onClick: () -> Unit) {
    PopupRow(label = shortcut.label, onClick = onClick) {
        val icon = shortcut.icon
        if (icon != null) {
            Image(icon, null, Modifier.size(28.dp), contentScale = ContentScale.Fit)
        } else {
            Icon(Icons.Rounded.Bolt, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** An action in the menu: App info, Remove, Rename. [destructive] ones are in the error colour. */
@Composable
fun PopupAction(icon: ImageVector, label: String, destructive: Boolean = false, onClick: () -> Unit) {
    val tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    PopupRow(
        label = label,
        labelColor = if (destructive) MaterialTheme.colorScheme.error else null,
        onClick = onClick,
    ) { Icon(icon, null, tint = tint) }
}

/** The line between an app's shortcuts and its actions. */
@Composable
fun PopupDivider() {
    HorizontalDivider(
        Modifier.padding(vertical = 6.dp, horizontal = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

/** A small heading inside the menu, such as a folder's or widget's name. */
@Composable
fun PopupTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 6.dp),
    )
}

@Composable
private fun PopupRow(
    label: String,
    onClick: () -> Unit,
    labelColor: androidx.compose.ui.graphics.Color? = null,
    leading: @Composable () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) { leading() }
        Spacer(Modifier.width(16.dp))
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = labelColor ?: MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
