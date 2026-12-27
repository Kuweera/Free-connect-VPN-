package com.kuweera.freeconnectvpn.core.common

import java.util.Locale

fun formatBytes(bytes: Long): String {
    require(bytes >= 0) { "bytes must not be negative" }
    if (bytes < 1024) return "$bytes B"
    var value = bytes / 1024.0
    val units = listOf("KB", "MB", "GB", "TB")
    var unit = 0
    while (value >= 1024 && unit < units.lastIndex) {
        value /= 1024
        unit++
    }
    return String.format(Locale.US, "%.1f %s", value, units[unit])
}

fun formatDuration(seconds: Long): String {
    require(seconds >= 0) { "seconds must not be negative" }
    return String.format(Locale.US, "%02d:%02d:%02d", seconds / 3600, seconds % 3600 / 60, seconds % 60)
}
