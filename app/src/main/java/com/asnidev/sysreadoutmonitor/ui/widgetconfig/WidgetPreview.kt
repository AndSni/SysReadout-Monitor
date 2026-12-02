package com.asnidev.sysreadoutmonitor.ui.widgetconfig

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.luminance
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.asnidev.sysreadoutmonitor.widget.SizeDp

/**
 * The live preview (spec 3.2): the real widget views from [PreviewData], applied to a
 * [FrameLayout] in an [AndroidView], on a two-tone checker so the transparency shows.
 *
 * Nothing in it can be tapped: the views have no PendingIntents ([PreviewData] builds them
 * without), the frame takes every touch from its children and blocks their focus, every
 * applied view loses its click listener, and an empty overlay on top eats the touches. For
 * TalkBack, the preview is one node with [description].
 *
 * It draws at [size] (dp) and shrinks with the same aspect ratio only when the space is
 * smaller, so the text inside wraps as on the home screen.
 *
 * @param frame null while the first sample is read: a progress indicator shows.
 */
@Composable
fun WidgetPreview(frame: PreviewFrame?, size: SizeDp, description: String, modifier: Modifier = Modifier) {
    // Mid greys in both themes: a dark and a light widget background both stay visible on them.
    val darkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val checkerLight = if (darkTheme) CHECKER_LIGHT_ON_DARK else CHECKER_LIGHT
    val checkerDark = if (darkTheme) CHECKER_DARK_ON_DARK else CHECKER_DARK
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val scale = WidgetPreviewSize.scale(
            size,
            if (constraints.hasBoundedWidth) maxWidth.value else Float.MAX_VALUE,
            if (constraints.hasBoundedHeight) maxHeight.value else Float.MAX_VALUE,
        )
        Box(
            Modifier
                .size((size.width * scale).dp, (size.height * scale).dp)
                // The last checker cells reach past the edge: clip them.
                .clipToBounds()
                .drawBehind { checker(CHECKER_CELL.toPx(), checkerLight, checkerDark) }
                .clearAndSetSemantics { contentDescription = description },
            contentAlignment = Alignment.Center,
        ) {
            if (frame == null) {
                CircularProgressIndicator()
            } else {
                AndroidView(
                    factory = { PreviewFrameLayout(it) },
                    update = { it.show(frame.views) },
                    modifier = Modifier
                        .requiredSize(size.width.dp, size.height.dp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        },
                )
            }
            // The empty overlay: every touch on the preview ends here.
            Box(
                Modifier.matchParentSize().pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) awaitPointerEvent().changes.forEach { it.consume() }
                    }
                },
            )
        }
    }
}

private val CHECKER_CELL: Dp = 8.dp
private val CHECKER_LIGHT = Color(0xFFB0B0B0)
private val CHECKER_DARK = Color(0xFF808080)
private val CHECKER_LIGHT_ON_DARK = Color(0xFF8A8A8A)
private val CHECKER_DARK_ON_DARK = Color(0xFF6A6A6A)

private fun androidx.compose.ui.graphics.drawscope.DrawScope.checker(cell: Float, light: Color, dark: Color) {
    drawRect(light)
    var y = 0f
    var row = 0
    while (y < size.height) {
        var x = if (row % 2 == 0) 0f else cell
        while (x < size.width) {
            drawRect(dark, Offset(x, y), Size(cell, cell))
            x += 2 * cell
        }
        y += cell
        row++
    }
}

/**
 * Holds the applied widget views. It intercepts every touch, so no child gets one; no child
 * can take focus; TalkBack does not see the children (the Compose node describes the preview).
 */
@SuppressLint("ViewConstructor")
private class PreviewFrameLayout(context: Context) : FrameLayout(context) {
    private var shown: RemoteViews? = null

    init {
        descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        isClickable = false
    }

    override fun onInterceptTouchEvent(ev: MotionEvent?): Boolean = true

    fun show(views: RemoteViews?) {
        if (views === shown) return
        shown = views
        if (views == null) {
            removeAllViews()
            return
        }
        try {
            val child = views.apply(context, this)
            notClickable(child)
            removeAllViews()
            addView(child, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        } catch (e: RuntimeException) {
            // A RemoteViews that this host cannot apply: keep the last picture.
            Log.w("SRM", "preview apply failed", e)
        }
    }

    private fun notClickable(v: View) {
        v.setOnClickListener(null)
        v.isClickable = false
        v.isLongClickable = false
        v.isFocusable = false
        if (v is ViewGroup) for (i in 0 until v.childCount) notClickable(v.getChildAt(i))
    }
}
