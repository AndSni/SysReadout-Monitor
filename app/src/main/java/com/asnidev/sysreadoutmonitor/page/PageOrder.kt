package com.asnidev.sysreadoutmonitor.page

import com.asnidev.sysreadoutmonitor.data.MonitorPrefs

/**
 * The order and visibility of the pages, for the settings screen and the conf page. Pure.
 * Conf is never part of it: it is not hidden or moved (it goes in a later version).
 */
object PageOrder {

    /** Every page but conf in the user's order, hidden ones included (they keep their place). */
    fun order(p: MonitorPrefs): List<Page> = Page.arrange(p.order, emptySet()) - Page.CONF

    /** The pages the tab strip shows, without conf: the same rule as [Page.arrange], so never empty. */
    fun shown(p: MonitorPrefs): List<Page> = Page.arrange(p.order, p.hidden) - Page.CONF

    /** False for conf, for a page that is not shown, and for the last page shown: one page always shows. */
    fun canHide(p: MonitorPrefs, page: Page): Boolean {
        val shown = shown(p)
        return page != Page.CONF && page in shown && shown.size > 1
    }

    /** Shows a hidden page, or hides a shown one when [canHide] allows it. */
    fun toggle(p: MonitorPrefs, page: Page): MonitorPrefs = when {
        page == Page.CONF -> p
        page !in shown(p) -> p.copy(hidden = p.hidden - page.tab)
        canHide(p, page) -> p.copy(hidden = p.hidden + page.tab)
        else -> p
    }

    /** Shows [page] (Undo of a hide); a page already shown stays as it is. */
    fun show(p: MonitorPrefs, page: Page): MonitorPrefs = if (page == Page.CONF || page in shown(p)) p else p.copy(hidden = p.hidden - page.tab)

    /** Moves [page] by [delta] places in [order] (up is negative), stopping at the ends. */
    fun moveBy(p: MonitorPrefs, page: Page, delta: Int): MonitorPrefs {
        val from = order(p).indexOf(page)
        return if (from < 0) p else move(p, page, from + delta)
    }

    /** Moves [page] to [toIndex] in [order] (a drag), clamped to the list. Conf or no change gives [p]. */
    fun move(p: MonitorPrefs, page: Page, toIndex: Int): MonitorPrefs {
        val list = order(p).toMutableList()
        val from = list.indexOf(page)
        if (from < 0) return p
        val to = toIndex.coerceIn(0, list.lastIndex)
        if (from == to) return p
        list.add(to, list.removeAt(from))
        return p.copy(order = list.map { it.tab })
    }
}
