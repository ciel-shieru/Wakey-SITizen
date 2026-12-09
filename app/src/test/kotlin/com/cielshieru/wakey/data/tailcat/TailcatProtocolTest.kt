package com.cielshieru.wakey.data.tailcat

import com.cielshieru.wakey.fakes.FakeClock
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class TailcatProtocolTest {
    @Test
    fun `pending response is retryable only before invitation expiry`() {
        val clock = FakeClock().apply { set(Instant.parse("2026-01-01T00:00:00Z")) }
        val expiry = clock.now().plusSeconds(2)
        assertTrue(isPendingPairing(409, clock.now(), expiry))
        assertFalse(isPendingPairing(200, clock.now(), expiry))
        assertFalse(isPendingPairing(410, clock.now(), expiry))
        clock.set(expiry)
        assertFalse(isPendingPairing(409, clock.now(), expiry))
    }

    @Test
    fun `tailcat requires enabled remote server mode`() {
        assertTrue(isTailcatActive("remote_server", true))
        assertTrue(isTailcatActive(null, true)) // persisted default is RemoteServer
        assertFalse(isTailcatActive("device_calendar", true))
        assertFalse(isTailcatActive("remote_server", false))
    }
}
