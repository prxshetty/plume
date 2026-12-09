package com.prxshetty.plume.keyboard

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class ExternalClearTest {
    private class Harness {
        var answer: Boolean? = null
        var pending: Runnable? = null
        var frozen = 0
        var resumed = 0
        var cleared = 0

        fun watcher() = ExternalClear(
            probe = { answer },
            freeze = { frozen++ },
            resume = { resumed++ },
            cleared = { cleared++ },
            schedule = { runnable, delay -> pending = runnable; assertEquals(EXTERNAL_CLEAR_DELAY_MS, delay) },
            unschedule = { if (pending === it) pending = null },
        )
    }

    @Before fun reset() = ExternalClearStats.reset()
    // Diagnostics reports the counts; a test must not leak a line into another test's expected report.
    @After fun clearStats() = ExternalClearStats.reset()

    @Test fun `an empty field after the wait ends the dictation`() {
        val h = Harness()
        val watcher = h.watcher()
        watcher.suspect()
        assertEquals(1, h.frozen)
        assertEquals(0, h.cleared)
        h.answer = true
        h.pending!!.run()
        assertEquals(1, h.cleared)
        assertEquals(0, h.resumed)
        assertEquals(1, ExternalClearStats.cleared)
    }

    @Test fun `a field that still has text resumes writes`() {
        val h = Harness()
        val watcher = h.watcher()
        watcher.suspect()
        h.answer = false
        h.pending!!.run()
        assertEquals(0, h.cleared)
        assertEquals(1, h.resumed)
        assertEquals(1, ExternalClearStats.resumed)
    }

    @Test fun `an unreadable editor does not end the dictation`() {
        val h = Harness()
        val watcher = h.watcher()
        watcher.suspect()
        h.answer = null
        h.pending!!.run()
        assertEquals(0, h.cleared)
        assertEquals(1, h.resumed)
    }

    @Test fun `our own composing end drops the suspicion`() {
        val h = Harness()
        val watcher = h.watcher()
        watcher.suspect()
        watcher.own()
        h.answer = true
        h.pending?.run()
        assertEquals(0, h.cleared)
        assertEquals(1, h.resumed)
        assertEquals(null, h.pending)
        assertEquals(1, ExternalClearStats.owned)
    }

    @Test fun `a second update does not extend the wait`() {
        val h = Harness()
        val watcher = h.watcher()
        watcher.suspect()
        val first = h.pending
        watcher.suspect()
        assertEquals(first, h.pending)
        assertEquals(1, ExternalClearStats.suspected)
    }

    @Test fun `cancelling the dictation drops the suspicion`() {
        val h = Harness()
        val watcher = h.watcher()
        watcher.suspect()
        watcher.cancel()
        h.answer = true
        h.pending?.run()
        assertEquals(0, h.cleared)
        assertEquals(1, ExternalClearStats.cancelled)
    }
}
