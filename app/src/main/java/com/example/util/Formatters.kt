package com.example.util

import java.util.Locale

object Formatters {
  fun formatBytes(bytes: Long): String {
    val b = bytes.coerceAtLeast(0L)
    return when {
      b < 1024L -> "$b B"
      b < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", b / 1024.0)
      b < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", b / (1024.0 * 1024.0))
      else -> String.format(Locale.US, "%.2f GB", b / (1024.0 * 1024.0 * 1024.0))
    }
  }

  fun formatSpeedMbps(mbps: Double): String {
    if (mbps < 0.0) return "Testing"
    if (mbps == 0.0) return "0.00 Mbps"
    return if (mbps < 1.0) {
      String.format(Locale.US, "%.0f Kbps", mbps * 1000.0)
    } else {
      String.format(Locale.US, "%.2f Mbps", mbps)
    }
  }

  fun formatPing(pingMs: Long): String =
    when {
      pingMs < 0L -> "Testing"
      pingMs == 0L -> "<1 ms"
      else -> "$pingMs ms"
    }

  fun formatDuration(seconds: Long): String {
    val s = seconds.coerceAtLeast(0L)
    val hrs = s / 3600
    val mins = (s % 3600) / 60
    val secs = s % 60
    return if (hrs > 0) {
      String.format(Locale.US, "%02d:%02d:%02d", hrs, mins, secs)
    } else {
      String.format(Locale.US, "%02d:%02d", mins, secs)
    }
  }
}
