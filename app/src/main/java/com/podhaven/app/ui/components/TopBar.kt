package com.podhaven.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation.NavBackStackEntry
import com.podhaven.app.R

/** What a screen wants in the sticky header. */
class HeaderSpec(val title: String, val onBack: (() -> Unit)?, val actions: (@Composable RowScope.() -> Unit)?)

/** Header specs keyed by back-stack entry, so a screen fading out can't overwrite the one fading in. */
class TopBarState { val specs = mutableStateMapOf<String, HeaderSpec>() }

val LocalTopBar = staticCompositionLocalOf { TopBarState() }

/** Call at the top of a screen to set the sticky header's title, back arrow and action buttons. */
@Composable
fun ScreenHeader(title: String, onBack: (() -> Unit)? = null, actions: (@Composable RowScope.() -> Unit)? = null) {
    val state = LocalTopBar.current
    val key = (LocalViewModelStoreOwner.current as? NavBackStackEntry)?.id ?: return
    SideEffect { state.specs[key] = HeaderSpec(title, onBack, actions) }
    DisposableEffect(key) { onDispose { state.specs.remove(key) } }
}

/** Sticky app header: Podhaven logo (goes Home), optional back, title, actions, thin accent border. */
@Composable
fun AppTopBar(entryId: String?, onHome: () -> Unit, menu: (@Composable androidx.compose.foundation.layout.RowScope.() -> Unit)? = null) {
    val spec = entryId?.let { LocalTopBar.current.specs[it] }
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.carbonTwill().windowInsetsPadding(WindowInsets.statusBars)) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(36.dp).clip(CircleShape).clickable(onClickLabel = "Home", onClick = onHome),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(painterResource(R.drawable.ic_launcher_background), null, Modifier.fillMaxSize())
                    Image(painterResource(R.drawable.ic_launcher_foreground), "Podhaven home", Modifier.fillMaxSize())
                }
                spec?.onBack?.let { back ->
                    IconButton(onClick = back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
                } ?: Box(Modifier.size(12.dp))
                Text(
                    spec?.title.orEmpty(), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                spec?.actions?.invoke(this)
                menu?.invoke(this)
            }
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.primary)
        }
    }
}

/**
 * Very subtle carbon-fibre twill: 2x2 woven blocks offset one cell per row, drawn at a few % opacity
 * over the bar colour, plus a faint top-to-bottom sheen. Cached, so it costs nothing per frame.
 */
fun Modifier.carbonTwill(overlay: Boolean = false): Modifier = this.drawWithCache {
    val cell = 3.dp.toPx()
    val light = androidx.compose.ui.graphics.Path()
    val cols = (size.width / cell).toInt() + 2
    val rows = (size.height / cell).toInt() + 2
    for (r in 0 until rows) for (c in 0 until cols) {
        if ((c + r) % 4 < 2) light.addRect(androidx.compose.ui.geometry.Rect(c * cell, r * cell, (c + 1) * cell, (r + 1) * cell))
    }
    val sheen = androidx.compose.ui.graphics.Brush.verticalGradient(
        listOf(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.025f), androidx.compose.ui.graphics.Color.Transparent),
    )
    onDrawWithContent {
        if (overlay) drawContent()
        drawPath(light, androidx.compose.ui.graphics.Color.White.copy(alpha = 0.028f))
        drawRect(sheen)
        if (!overlay) drawContent()
    }
}
