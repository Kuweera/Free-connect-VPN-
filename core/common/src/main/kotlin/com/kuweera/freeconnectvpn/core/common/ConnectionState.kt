package com.kuweera.freeconnectvpn.core.common

sealed interface ConnectionState {
    data object Disconnected : ConnectionState
    data object Connecting : ConnectionState
    data object Connected : ConnectionState
    data object Reconnecting : ConnectionState
    data class Error(val message: String) : ConnectionState

    /** Connected is reachable only through an attempt, never directly. */
    fun canMoveTo(next: ConnectionState): Boolean = when (this) {
        Disconnected -> next == Connecting
        Connecting -> next == Connected || next == Disconnected || next is Error
        Connected -> next == Reconnecting || next == Disconnected || next is Error
        Reconnecting -> next == Connected || next == Disconnected || next is Error
        is Error -> next == Connecting || next == Disconnected
    }
}
