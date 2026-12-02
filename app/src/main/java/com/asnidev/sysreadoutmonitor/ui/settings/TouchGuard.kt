package com.asnidev.sysreadoutmonitor.ui.settings

import android.annotation.SuppressLint
import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.platform.LocalView

/**
 * Tapjacking protection for windows of our own that are not the activity's (security review L9):
 * a ModalBottomSheet and an AlertDialog draw in their own window, so the activity's
 * `filterTouchesWhenObscured` does not reach them. Call it once inside the sheet's or the
 * dialog's content: it sets the flag on the root view of that window.
 */
@Composable
fun FilterObscuredTouches() {
    val view = LocalView.current
    DisposableEffect(view) {
        view.rootView.filterTouchesWhenObscured = true
        onDispose { }
    }
}

/** Android's flags on a touch that came through another app's window. Pure. */
object Obscured {
    /** [MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED] is API 29; older versions never set it, so the check is safe. */
    @SuppressLint("InlinedApi")
    private const val FLAGS = MotionEvent.FLAG_WINDOW_IS_OBSCURED or MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED

    fun of(flags: Int): Boolean = flags and FLAGS != 0
}

/**
 * For a button that gives consent: a tap whose touch-down came through another window is
 * ignored, also when the window flag above is not there. Put [modifier] on the button and wrap
 * its onClick with [guard]. A click from TalkBack or a key has no touch and stays allowed.
 */
class TouchGuard {
    private var downObscured = false

    /** Reads each touch-down's flags. It never takes the touch, so the button works as usual. */
    @OptIn(ExperimentalComposeUiApi::class)
    val modifier: Modifier = Modifier.pointerInteropFilter { e ->
        if (e.actionMasked == MotionEvent.ACTION_DOWN) downObscured = Obscured.of(e.flags)
        false
    }

    fun guard(action: () -> Unit): () -> Unit = { if (!downObscured) action() }
}

@Composable
fun rememberTouchGuard(): TouchGuard = remember { TouchGuard() }
