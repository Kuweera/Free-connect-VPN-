package com.kuweera.freeconnectvpn.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommonTest {
    @Test fun cannotJumpStraightToConnected() {
        assertFalse(ConnectionState.Disconnected.canMoveTo(ConnectionState.Connected))
        assertFalse(ConnectionState.Error("x").canMoveTo(ConnectionState.Connected))
    }

    @Test fun normalLifecycleIsAllowed() {
        assertTrue(ConnectionState.Disconnected.canMoveTo(ConnectionState.Connecting))
        assertTrue(ConnectionState.Connecting.canMoveTo(ConnectionState.Connected))
        assertTrue(ConnectionState.Connected.canMoveTo(ConnectionState.Reconnecting))
        assertTrue(ConnectionState.Reconnecting.canMoveTo(ConnectionState.Connected))
        assertTrue(ConnectionState.Connected.canMoveTo(ConnectionState.Disconnected))
    }

    @Test fun formatsBytes() {
        assertEquals("0 B", formatBytes(0))
        assertEquals("1023 B", formatBytes(1023))
        assertEquals("1.5 KB", formatBytes(1536))
        assertEquals("1.0 GB", formatBytes(1L shl 30))
    }

    @Test fun formatsDuration() {
        assertEquals("00:00:00", formatDuration(0))
        assertEquals("01:01:01", formatDuration(3661))
    }
}
