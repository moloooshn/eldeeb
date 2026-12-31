package com.mohamedsaad.eldeeb.ui

import androidx.compose.ui.text.TextStyle
import com.mohamedsaad.eldeeb.R
import java.util.Locale

/**
 * Every number the interface shows passes through here, so it reads the same on every screen
 * in whichever language is on: Latin digits (what he types and what aria2 reports), the unit
 * as a translated word, and the digits isolated from the sentence around them.
 *
 * The units are resources - «ميجا» / «MB», «باقي» / «left» - because the same number has to be
 * able to speak English without a second copy of this file.
 */

/** Numbers must not change width while they update, or the line shifts on every poll. */
val TabularNumbers = TextStyle(fontFeatureSettings = "tnum")

private fun digits(value: Double, decimals: Int): String =
    Bidi.ltr(String.format(Locale.US, "%.${decimals}f", value))

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> Strings.get(R.string.unit_gb, digits(gb, 2))
        mb >= 1.0 -> Strings.get(R.string.unit_mb, digits(mb, 1))
        kb >= 1.0 -> Strings.get(R.string.unit_kb, digits(kb, 0))
        else -> Strings.get(R.string.unit_bytes, Bidi.ltr(bytes))
    }
}

fun formatSpeed(bytesPerSecond: Long): String =
    if (bytesPerSecond <= 0L) "0" else Strings.get(R.string.per_second, formatBytes(bytesPerSecond))

fun formatEta(seconds: Long): String {
    if (seconds <= 0L) return ""
    val minutes = seconds / 60
    val secs = seconds % 60

    fun unit(n: Long, one: Int, two: Int, many: Int) = when (n) {
        1L -> Strings.get(one)
        2L -> Strings.get(two)
        else -> Strings.get(many, Bidi.ltr(n))
    }

    val body = when {
        minutes >= 60 -> {
            val hours = unit(minutes / 60, R.string.dur_hour, R.string.dur_hour_two, R.string.dur_hours)
            val rest = minutes % 60
            if (rest == 0L) {
                hours
            } else {
                hours + " " + unit(rest, R.string.dur_minute, R.string.dur_minute_two, R.string.dur_minutes)
            }
        }
        minutes > 0 -> unit(minutes, R.string.dur_minute, R.string.dur_minute_two, R.string.dur_minutes)
        else -> unit(secs, R.string.dur_second, R.string.dur_second_two, R.string.dur_seconds)
    }
    return Strings.get(R.string.eta_format, body)
}

fun formatPercent(fraction: Float): String =
    Strings.get(R.string.percent, digits((fraction * 100f).coerceIn(0f, 100f).toDouble(), 0))

fun formatKbps(kbps: Int): String = when {
    kbps >= 1024 -> Strings.get(R.string.speed_mb, digits(kbps / 1024.0, 1))
    else -> Strings.get(R.string.speed_kb, Bidi.ltr(kbps))
}
