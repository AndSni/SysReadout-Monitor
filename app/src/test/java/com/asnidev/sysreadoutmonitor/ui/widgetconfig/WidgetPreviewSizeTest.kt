package com.asnidev.sysreadoutmonitor.ui.widgetconfig

import com.asnidev.sysreadoutmonitor.widget.SizeDp
import com.asnidev.sysreadoutmonitor.widget.WidgetKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetPreviewSizeTest {

    @Test
    fun defaultsAreFourByTwoAndTwoByTwo() {
        assertEquals(4 to 2, WidgetPreviewSize.cells(WidgetKind.DIGITS))
        assertEquals(4 to 2, WidgetPreviewSize.cells(WidgetKind.GRAPH))
        assertEquals(2 to 2, WidgetPreviewSize.cells(WidgetKind.GAUGE))
        assertEquals(57, WidgetPreviewSize.cellsToDp(1))
        assertEquals(130, WidgetPreviewSize.cellsToDp(2))
        assertEquals(276, WidgetPreviewSize.cellsToDp(4))
        assertEquals(57, WidgetPreviewSize.cellsToDp(0))
        assertEquals(SizeDp(276, 130), WidgetPreviewSize.default(WidgetKind.DIGITS))
        assertEquals(SizeDp(130, 130), WidgetPreviewSize.default(WidgetKind.GAUGE))
    }

    @Test
    fun theLaunchersSizeWinsWhenKnown() {
        assertEquals(SizeDp(300, 140), WidgetPreviewSize.of(WidgetKind.DIGITS, SizeDp(300, 140)))
        // Unknown (0), half known, or none: the default.
        assertEquals(SizeDp(276, 130), WidgetPreviewSize.of(WidgetKind.GRAPH, SizeDp.UNKNOWN))
        assertEquals(SizeDp(130, 130), WidgetPreviewSize.of(WidgetKind.GAUGE, SizeDp(140, 0)))
        assertEquals(SizeDp(130, 130), WidgetPreviewSize.of(WidgetKind.GAUGE, null))
        assertTrue(SizeDp(1, 1).known)
        assertFalse(SizeDp(-1, 50).known)
    }

    @Test
    fun optionsFollowTheOrientation() {
        assertEquals(SizeDp(200, 180), SizeDp.fromOptions(200, 260, 120, 180, landscape = false))
        assertEquals(SizeDp(260, 120), SizeDp.fromOptions(200, 260, 120, 180, landscape = true))
    }

    @Test
    fun scaleOnlyShrinks() {
        val s = SizeDp(276, 130)
        assertEquals(1f, WidgetPreviewSize.scale(s, 400f, 400f), 0f)
        assertEquals(0.5f, WidgetPreviewSize.scale(s, 138f, 400f), 1e-6f)
        assertEquals(0.5f, WidgetPreviewSize.scale(s, 400f, 65f), 1e-6f)
        // The smaller of the two wins, so the aspect ratio stays.
        assertEquals(0.25f, WidgetPreviewSize.scale(s, 69f, 65f), 1e-6f)
        // Nothing to fit, or no space measured yet: no scale.
        assertEquals(1f, WidgetPreviewSize.scale(SizeDp.UNKNOWN, 10f, 10f), 0f)
        assertEquals(1f, WidgetPreviewSize.scale(s, 0f, 10f), 0f)
    }

    @Test
    fun consentSheetOnlyForANewWidgetWithoutConsent() {
        assertEquals(ConfirmStep.ASK_CONSENT, WidgetConfigText.confirmStep(isNew = true, consentCurrent = false))
        assertEquals(ConfirmStep.SAVE, WidgetConfigText.confirmStep(isNew = true, consentCurrent = true))
        assertEquals(ConfirmStep.SAVE, WidgetConfigText.confirmStep(isNew = false, consentCurrent = false))
        assertEquals("Add widget", WidgetConfigText.confirm(true))
        assertEquals("Save", WidgetConfigText.confirm(false))
    }

    @Test
    fun debugTabExtra() {
        assertEquals(ConfigTab.COLOURS, ConfigTab.byExtra("colours"))
        assertEquals(ConfigTab.LAYOUT, ConfigTab.byExtra(" Layout "))
        assertEquals(ConfigTab.VALUES, ConfigTab.byExtra("values"))
        assertEquals(ConfigTab.VALUES, ConfigTab.byExtra("colors"))
        assertEquals(ConfigTab.VALUES, ConfigTab.byExtra(null))
    }
}
