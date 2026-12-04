package com.podhaven.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private val ITEM = 40.dp

/** Scrolling wheel (3 rows visible, middle row selected) that snaps to an item. */
@Composable
fun <T> WheelPicker(items: List<T>, selected: T, onSelect: (T) -> Unit, label: (T) -> String, modifier: Modifier = Modifier.width(72.dp)) {
    val start = items.indexOf(selected).coerceAtLeast(0)
    val state = rememberLazyListState(initialFirstVisibleItemIndex = start)
    val itemPx = with(LocalDensity.current) { ITEM.toPx() }
    val centre by remember {
        derivedStateOf { (state.firstVisibleItemIndex + if (state.firstVisibleItemScrollOffset > itemPx / 2) 1 else 0).coerceIn(0, items.lastIndex) }
    }
    LaunchedEffect(centre) { onSelect(items[centre]) }
    Box(modifier.height(ITEM * 3), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxWidth().height(ITEM).background(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.shapes.small))
        LazyColumn(
            state = state, flingBehavior = rememberSnapFlingBehavior(state),
            contentPadding = PaddingValues(vertical = ITEM), horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth().height(ITEM * 3),
        ) {
            items(items.size) { i ->
                Box(Modifier.height(ITEM).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(label(items[i]), style = MaterialTheme.typography.titleLarge,
                        fontWeight = if (i == centre) FontWeight.Bold else FontWeight.Normal,
                        color = if (i == centre) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.alpha(if (i == centre) 1f else 0.6f))
                }
            }
        }
    }
}
