/**
 * The "back to top" button of the feed's list and of articles, as Loom's: out of the way while
 * reading down, there as soon as the reader starts scrolling back up.
 */
package app.vela.launcher.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.vela.launcher.R
import kotlinx.coroutines.launch

/**
 * The button itself. [position] says how far down the list is: any number that grows on the way
 * down and is 0 at the top. [onTop] scrolls it back.
 */
@Composable
fun BackToTopButton(position: () -> Long, onTop: suspend () -> Unit, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val positionNow by rememberUpdatedState(position)
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        var last = positionNow()
        snapshotFlow { positionNow() }.collect { now ->
            shown = when {
                now <= 0L -> false
                now < last -> true
                now > last -> false
                else -> shown
            }
            last = now
        }
    }
    AnimatedVisibility(
        visible = shown,
        modifier = modifier.navigationBarsPadding().padding(PageGutter),
        enter = scaleIn() + fadeIn(),
        exit = scaleOut() + fadeOut(),
    ) {
        FloatingActionButton(
            onClick = { scope.launch { onTop() } },
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ) {
            Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = stringResource(R.string.back_to_top))
        }
    }
}
