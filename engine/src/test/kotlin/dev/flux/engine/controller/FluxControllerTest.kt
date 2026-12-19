package dev.flux.engine.controller

import dev.flux.engine.model.DownloadState
import dev.flux.engine.model.DownloadStateTransitions
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FluxControllerTest {

    @Test
    fun enforcesValidLifecycleTransitions() {
        assertTrue(DownloadStateTransitions.canTransition(DownloadState.CREATED, DownloadState.QUEUED))
        assertTrue(DownloadStateTransitions.canTransition(DownloadState.QUEUED, DownloadState.RESOLVING))
        assertTrue(DownloadStateTransitions.canTransition(DownloadState.RESOLVING, DownloadState.DOWNLOADING))
        assertTrue(DownloadStateTransitions.canTransition(DownloadState.DOWNLOADING, DownloadState.VERIFYING))
        assertTrue(DownloadStateTransitions.canTransition(DownloadState.VERIFYING, DownloadState.PUBLISHING))
        assertTrue(DownloadStateTransitions.canTransition(DownloadState.PUBLISHING, DownloadState.COMPLETED))

        // Invalid shortcuts must be rejected
        assertFalse(DownloadStateTransitions.canTransition(DownloadState.CREATED, DownloadState.COMPLETED))
        assertFalse(DownloadStateTransitions.canTransition(DownloadState.DOWNLOADING, DownloadState.COMPLETED))
        assertFalse(DownloadStateTransitions.canTransition(DownloadState.PAUSED, DownloadState.DOWNLOADING))
        assertFalse(DownloadStateTransitions.canTransition(DownloadState.COMPLETED, DownloadState.DOWNLOADING))
    }

    @Test
    fun identifiesTerminalAndActiveStates() {
        assertTrue(DownloadState.COMPLETED.isTerminal)
        assertTrue(DownloadState.FAILED.isTerminal)
        assertTrue(DownloadState.CANCELLED.isTerminal)
        assertFalse(DownloadState.PAUSED.isTerminal)
        assertTrue(DownloadState.DOWNLOADING.isActive)
        assertTrue(DownloadState.VERIFYING.isActive)
    }
}
