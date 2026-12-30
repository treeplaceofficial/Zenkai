package com.zenkai.recorder.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayHostStateTest {
    private fun dialog(key: String, dismissible: Boolean = true, onDismiss: () -> Unit = {}): DialogOverlayEntry =
        DialogOverlayEntry(
            key = key,
            onDismissRequest = onDismiss,
            dismissible = dismissible,
            maxWidth = com.zenkai.recorder.ui.theme.ZenkaiDesignGrid.DialogMaxWidth,
            title = null,
            scrollable = true,
            confirmButton = {},
            dismissButton = null,
            text = null,
        )

    @Test
    fun deduplicatesByKeyAndTracksLifecycleToRemoved() {
        val host = ZenkaiOverlayHostState()
        val first = dialog("confirm_delete")
        val dup = dialog("confirm_delete")

        host.addModal(first)
        host.addModal(dup)
        assertEquals(1, host.modals.size)
        assertEquals(OverlayLifecycle.ENTERING, first.lifecycle)
        assertTrue(host.hasDialog)

        first.progress = 0.75f
        assertEquals(0.75f, host.effectiveOverlayProgress, 0.001f)

        // Transition to EXITING keeps modal active (barrier + Back ownership) until completeRemoval.
        host.requestExit(first)
        assertEquals(OverlayLifecycle.EXITING, first.lifecycle)
        assertTrue(host.hasDialog)

        // Parallel exit request is a no-op.
        host.requestExit(first)
        assertEquals(OverlayLifecycle.EXITING, first.lifecycle)

        host.completeRemoval(first)
        assertEquals(OverlayLifecycle.REMOVED, first.lifecycle)
        assertFalse(host.hasDialog)
        assertEquals(0f, host.effectiveOverlayProgress, 0.001f)
    }

    @Test
    fun dismissIgnoredDuringExitingAndWhenNotDismissible() {
        val host = ZenkaiOverlayHostState()
        var dismissed = 0
        val modal = dialog("k1", dismissible = true) { dismissed++ }
        host.addModal(modal)

        host.dispatchDismiss(modal)
        assertEquals(1, dismissed)

        host.requestExit(modal)
        host.dispatchDismiss(modal)
        assertEquals(1, dismissed)

        val locked = dialog("k2", dismissible = false) { dismissed++ }
        host.addModal(locked)
        host.dispatchDismiss(locked)
        assertEquals(1, dismissed)
    }
}
