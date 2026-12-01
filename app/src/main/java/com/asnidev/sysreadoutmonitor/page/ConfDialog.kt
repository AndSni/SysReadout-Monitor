package com.asnidev.sysreadoutmonitor.page

import com.asnidev.sysreadoutmonitor.term.Line
import com.asnidev.sysreadoutmonitor.term.Span
import com.asnidev.sysreadoutmonitor.term.Tap
import com.asnidev.sysreadoutmonitor.term.Tone

/** The dialogs the app shows over its pages, as terminal text with links for the answers. */
enum class ConfDialog {
    /** Before widgets are on for the first time: what running in the background means. */
    DISCLAIMER,
    /** Before `wake_lock` goes on: what waking the phone each minute costs. */
    WAKE_LOCK;

    fun lines(intervalSec: Int): List<Line> {
        fun text(s: String, tone: Tone = Tone.FG) = Line(listOf(Span(s, tone)), indent = 2)
        fun item(s: String) = Line(listOf(Span("- $s")), indent = 2)
        fun answers(yes: String, yesTap: Tap, noTap: Tap) = Line(
            listOf(Span("[ $yes ]", Tone.LINK, yesTap), Span("   "), Span("[ cancel ]", Tone.LINK, noTap)),
        )
        return when (this) {
            DISCLAIMER -> listOf(
                Line(listOf(Span("# live widgets: read this first", Tone.KEY))),
                Line.BLANK,
                text("when you switch widgets on, SR Monitor:"),
                item("runs in the background as a foreground service, with a permanent, silent notification;"),
                item("reads the values your widgets and the notification show every ${intervalSec}s while the screen is on, and once a minute while it is off;"),
                item("keeps 24 hours of history on this phone only, and sends nothing anywhere;"),
                item("uses some battery: $BATTERY_COST"),
                item("can be switched off at any time, in conf › [widgets] or from the notification."),
                text("the notification is hidden on the lock screen by default (lock_screen in conf › [widgets])."),
                Line.BLANK,
                text("android 13 and newer ask next whether SR Monitor may show notifications.", Tone.DIM),
                text("if you refuse, the notification and its \"switch off\" button don't show; switch widgets off in conf › [widgets].", Tone.DIM),
                Line.BLANK,
                answers("accept, switch on", Tap.WidgetsConsent(true), Tap.WidgetsConsent(false)),
            )
            WAKE_LOCK -> listOf(
                Line(listOf(Span("# wake_lock: battery warning", Tone.KEY))),
                Line.BLANK,
                text("with wake_lock on, an alarm wakes the phone from deep sleep about once a minute (android may allow it less often) and keeps it awake for one sample, at most 10 s. the history then has no gaps, but the phone sleeps less and the battery lasts noticeably less."),
                text("for debugging or a full day's log. leave it off otherwise.", Tone.DIM),
                Line.BLANK,
                answers("switch on", Tap.Conf(ConfAction.WakeLockOn), Tap.Conf(ConfAction.CloseDialog)),
            )
        }
    }

    companion object {
        /** Measured cost, also in docs/MANUAL.md and docs/BRIEF.md. */
        const val BATTERY_COST = "on the test emulator about 0.7 % of one cpu core with 3 widgets at 2 s (0.3 % at 5 s), and almost none with the screen off;"
    }
}
