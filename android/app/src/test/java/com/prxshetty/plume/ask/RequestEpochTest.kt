package com.prxshetty.plume.ask

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RequestEpochTest {
    /** Cancel then tap again: the first request may still be winding down, but only the second may deliver. */
    @Test fun aCancelledRequestCannotDeliverIntoTheNextOne() {
        val epoch = RequestEpoch()
        val first = epoch.begin()
        assertTrue(epoch.isCurrent(first))
        epoch.cancel()
        val second = epoch.begin()
        assertFalse(epoch.isCurrent(first))
        assertTrue(epoch.isCurrent(second))
    }

    @Test fun aNewRequestRetiresTheEarlierToken() {
        val epoch = RequestEpoch()
        val token = epoch.begin()
        epoch.begin()
        assertFalse(epoch.isCurrent(token))
    }
}
