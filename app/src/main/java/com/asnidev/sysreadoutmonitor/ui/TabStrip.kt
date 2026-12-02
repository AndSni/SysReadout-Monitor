package com.asnidev.sysreadoutmonitor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asnidev.sysreadoutmonitor.page.Page

private val tabText = TextStyle(color = Breeze.foreground, fontSize = 14.sp)

/**
 * Konsole's tab bar: the active tab on the faint background, the others on the
 * normal one, thin separators. Tabs use the system UI font, as Konsole's do.
 */
@Composable
fun TabStrip(pages: List<Page>, current: Int, onSelect: (Int) -> Unit, onSettings: () -> Unit) {
    val state = rememberLazyListState()
    // Keep the active tab in view, with its left neighbour showing when there is one.
    LaunchedEffect(current) { state.animateScrollToItem((current - 1).coerceAtLeast(0)) }
    Column(Modifier.fillMaxWidth()) {
        // The tabs scroll; the separator and the gear stay at the right end. A LazyRow can't be
        // measured for intrinsic sizes, so the tabs are measured first and set the strip's height.
        Layout(
            content = {
                Tabs(pages, current, state, onSelect)
                Box(Modifier.background(Breeze.backgroundFaint))
                Gear(onSettings)
            },
        ) { measurables, constraints ->
            val (tabsM, separatorM, gearM) = measurables
            val gearWidth = GEAR_SIZE.roundToPx()
            val separatorWidth = 1.dp.roundToPx()
            val tabsWidth = (constraints.maxWidth - gearWidth - separatorWidth).coerceAtLeast(0)
            val tabs = tabsM.measure(Constraints(maxWidth = tabsWidth, maxHeight = constraints.maxHeight))
            val height = maxOf(tabs.height, MIN_HEIGHT.roundToPx())
            val separator = separatorM.measure(Constraints.fixed(separatorWidth, height))
            // Under 48 dp high, Compose extends the gear's touch area to 48 dp by itself.
            val gear = gearM.measure(Constraints.fixed(gearWidth, height))
            layout(constraints.maxWidth, height) {
                tabs.place(0, 0)
                separator.place(tabsWidth, 0)
                gear.place(tabsWidth + separatorWidth, 0)
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Breeze.backgroundFaint))
    }
}

@Composable
private fun Tabs(pages: List<Page>, current: Int, state: LazyListState, onSelect: (Int) -> Unit) {
    LazyRow(state = state) {
        itemsIndexed(pages, key = { _, p -> p.tab }) { i, page ->
            Row(Modifier.height(IntrinsicSize.Min)) {
                Box(
                    Modifier
                        .background(if (i == current) Breeze.backgroundFaint else Breeze.background)
                        .clickable { onSelect(i) }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    BasicText(page.tab, style = tabText, maxLines = 1)
                }
                Box(Modifier.width(1.dp).fillMaxHeight().background(Breeze.backgroundFaint))
            }
        }
    }
}

/**
 * The only icon on the terminal screen (owner decision): the platform's symbol for settings,
 * as a vector, never a font glyph. A 2 dp ring in the key blue shows keyboard focus.
 */
@Composable
private fun Gear(onSettings: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    CompositionLocalProvider(LocalContentColor provides Breeze.foreground) {
        IconButton(
            onClick = onSettings,
            interactionSource = interaction,
            modifier = Modifier
                .background(Breeze.background)
                .then(if (focused) Modifier.border(2.dp, Breeze.foregroundIntense) else Modifier),
        ) {
            Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = Breeze.foreground)
        }
    }
}

private val GEAR_SIZE = 48.dp
/** The tabs set the height; this only keeps the icon whole if they ever measure smaller. */
private val MIN_HEIGHT = 24.dp
