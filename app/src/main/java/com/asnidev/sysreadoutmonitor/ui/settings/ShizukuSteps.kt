package com.asnidev.sysreadoutmonitor.ui.settings

import com.asnidev.sysreadoutmonitor.monitor.ShizukuState

/** The four setup steps of spec 2.8, the same as the conf page's. */
enum class ShizukuStep(val title: String) {
    INSTALL("Install Shizuku"),
    START("Start Shizuku"),
    ALLOW("Allow SR Monitor"),
    ACCESS("Usage and notification access through Shizuku"),
}

/** Done, the one to do now, or after an earlier step. Shown as an icon plus this word. */
enum class StepStatus(val word: String) { DONE("Done"), NEXT("Next"), LOCKED("Locked") }

data class StepState(val step: ShizukuStep, val status: StepStatus)

/** What the card's one action button does; null when there is nothing to do. */
enum class ShizukuAction(val label: String) {
    /** Shizuku's download page (Play Store and GitHub), only on a tap. */
    INSTALL("Get Shizuku"),
    UPDATE("Update Shizuku"),
    OPEN_APP("Open Shizuku"),
    ALLOW("Allow"),
    /** Usage and notification access through Shizuku's shell. */
    GRANT_ACCESS("Switch on"),
    RESTART_HELPER("Restart helper"),
}

/** The Shizuku card's content from the bridge state. Pure, so every state has a test. */
object ShizukuSteps {

    /**
     * The four steps. [accessMissing]: usage or notification access is not granted.
     * [ShizukuState.OFF] (the bridge is not held, so nothing is known) claims nothing: every
     * step is locked. Step 4 is Done when the access is there, also when it was granted in
     * Android's settings and not through Shizuku.
     */
    fun steps(state: ShizukuState, accessMissing: Boolean): List<StepState> {
        val off = state == ShizukuState.OFF
        val installed = !off && state != ShizukuState.NOT_INSTALLED && state != ShizukuState.UNSUPPORTED
        val running = installed && state != ShizukuState.NOT_RUNNING
        val allowed = running && state != ShizukuState.NO_PERMISSION
        fun status(done: Boolean, previousDone: Boolean) = when {
            done -> StepStatus.DONE
            previousDone -> StepStatus.NEXT
            else -> StepStatus.LOCKED
        }
        return listOf(
            StepState(ShizukuStep.INSTALL, status(installed, previousDone = !off)),
            StepState(ShizukuStep.START, status(running, installed)),
            StepState(ShizukuStep.ALLOW, status(allowed, running)),
            StepState(ShizukuStep.ACCESS, status(allowed && !accessMissing, allowed)),
        )
    }

    /** The status line of spec 2.8. */
    fun statusWord(state: ShizukuState, isSui: Boolean): String = when (state) {
        ShizukuState.READY -> "Connected"
        ShizukuState.CONNECTING -> "Connecting"
        ShizukuState.NOT_INSTALLED -> "Not installed"
        ShizukuState.NOT_RUNNING -> "Installed, not running"
        ShizukuState.UNSUPPORTED -> "Too old (needs version 11 or newer)"
        ShizukuState.NO_PERMISSION -> "Running, not allowed yet"
        ShizukuState.FAILING -> "Helper keeps failing"
        ShizukuState.OFF -> "Off"
    } + if (isSui && state != ShizukuState.OFF) " (Sui, root)" else ""

    /** True for the states where Shizuku gives the shell's access. */
    fun connected(state: ShizukuState): Boolean = state == ShizukuState.READY

    /** The button of the step marked NEXT, or the helper restart. */
    fun action(state: ShizukuState, accessMissing: Boolean): ShizukuAction? = when (state) {
        ShizukuState.NOT_INSTALLED -> ShizukuAction.INSTALL
        ShizukuState.UNSUPPORTED -> ShizukuAction.UPDATE
        ShizukuState.NOT_RUNNING -> ShizukuAction.OPEN_APP
        ShizukuState.NO_PERMISSION -> ShizukuAction.ALLOW
        ShizukuState.FAILING -> ShizukuAction.RESTART_HELPER
        ShizukuState.READY, ShizukuState.CONNECTING -> if (accessMissing) ShizukuAction.GRANT_ACCESS else null
        ShizukuState.OFF -> null
    }

    /** The step that [action] belongs to (the helper restart belongs to no step). */
    fun actionStep(action: ShizukuAction): ShizukuStep? = when (action) {
        ShizukuAction.INSTALL, ShizukuAction.UPDATE -> ShizukuStep.INSTALL
        ShizukuAction.OPEN_APP -> ShizukuStep.START
        ShizukuAction.ALLOW -> ShizukuStep.ALLOW
        ShizukuAction.GRANT_ACCESS -> ShizukuStep.ACCESS
        ShizukuAction.RESTART_HELPER -> null
    }

    /** The text behind "How to start it" (spec 2.8), from the conf page. */
    const val HOW_TO_START =
        "Android 11 and newer: in Shizuku, choose \"Start via wireless debugging\" and follow its pairing steps " +
            "(Developer options must be on). Older Android: start it once from a computer with adb. With root: start " +
            "it with root, and it starts itself after a restart of the phone."

    /** Spec 2.6 and the conf page's notes. */
    const val ABOUT =
        "Optional. Shizuku lets apps you allow use the shell's access (as adb has), so SR Monitor can also show " +
            "processes, connections, per-core load, temperatures, wake locks, battery use per app and logcat. " +
            "Everything else works without it."

    const val AFTER_RESTART =
        "Without root, Shizuku stops when the phone restarts. Start it again in the Shizuku app (step 2)."

    /** The status line while the state is not known yet (the first frame of a screen). */
    const val CHECKING = "Checking…"

    const val ACCESS_NOTE = "The same switches as in Android's settings. They stay on after Shizuku stops."
}
