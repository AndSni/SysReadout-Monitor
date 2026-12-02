package com.asnidev.sysreadoutmonitor.widget

/** The three notifications of the background service (spec 4.2), each with its id and channel. */
enum class NotifKind(val id: Int, val channel: String) {
    /** Type a, the status-bar value. */
    STATUS(0x5245, Channels.STATUS),

    /** Type b, the permanent readout (the id of 0.2.0's one notification). */
    READOUT(0x5244, Channels.READOUT),

    /** The minimal notification while only widgets are on. */
    SERVICE(0x5246, Channels.SERVICE);

    /** The name in intents and the `dismissedNotice` setting. */
    val tag: String get() = name.lowercase()

    companion object {
        fun byTag(s: String?): NotifKind? = entries.firstOrNull { it.tag == s }
    }
}

/** What to post now: [startForeground] first (null: no change of anchor), then [notify], then [cancel]. */
data class PostPlan(val startForeground: NotifKind?, val notify: List<NotifKind>, val cancel: List<NotifKind>)

/**
 * The anchor rule (spec 4.2): a foreground service has one notification of its own. Pure.
 */
object Anchor {

    /** The readout first, then the status-bar value, then the minimal one for widgets; null when nothing is on. */
    fun anchor(statusOn: Boolean, readoutOn: Boolean, widgetsOn: Boolean): NotifKind? = when {
        readoutOn -> NotifKind.READOUT
        statusOn -> NotifKind.STATUS
        widgetsOn -> NotifKind.SERVICE
        else -> null
    }

    /** The notifications that must show: each type that is on, and the minimal one only as the anchor. */
    fun wanted(statusOn: Boolean, readoutOn: Boolean, widgetsOn: Boolean): Set<NotifKind> = buildSet {
        if (readoutOn) add(NotifKind.READOUT)
        if (statusOn) add(NotifKind.STATUS)
        if (!readoutOn && !statusOn && widgetsOn) add(NotifKind.SERVICE)
    }

    /** The anchor among [wanted], in the order of [anchor]. */
    fun of(wanted: Set<NotifKind>): NotifKind? = when {
        NotifKind.READOUT in wanted -> NotifKind.READOUT
        NotifKind.STATUS in wanted -> NotifKind.STATUS
        NotifKind.SERVICE in wanted -> NotifKind.SERVICE
        else -> null
    }

    /**
     * From what shows ([old], with [oldAnchor] as the foreground one) to [wanted]:
     * 1. `startForeground` with the new anchor, when it changed. Android cancels the old
     *    foreground notification when the id changes, so
     * 2. the old anchor is posted again with `notify` when it is still wanted, and so is each
     *    newly wanted type that is not the anchor;
     * 3. then the types that are off are cancelled.
     * With nothing wanted, there is no anchor: the service stops and every old one is cancelled.
     */
    fun plan(old: Set<NotifKind>, oldAnchor: NotifKind?, wanted: Set<NotifKind>): PostPlan {
        val anchor = of(wanted)
        val anchorChanged = anchor != oldAnchor
        val notify = wanted.filter { k ->
            k != anchor && (k !in old || (anchorChanged && k == oldAnchor))
        }.sortedBy { it.ordinal }
        val cancel = (old - wanted).sortedBy { it.ordinal }
        return PostPlan(if (anchorChanged) anchor else null, notify, cancel)
    }
}
