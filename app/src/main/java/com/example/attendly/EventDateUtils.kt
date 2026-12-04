package com.example.attendly

import java.text.SimpleDateFormat
import java.util.Locale

object EventDateUtils {

    private val dateTimePatterns = listOf(
        "MMM d, yyyy h:mma",
        "MMM d, yyyy ha",
        "MMM d, yyyy"
    )

    fun parseStartTimestamp(dateTime: String): Long {
        val parts = dateTime.split("|")
        val datePart = parts.getOrNull(0)?.trim()?.replace(".", "") ?: return Long.MAX_VALUE
        val startTimePart = parts.getOrNull(1)?.substringBefore("-")?.trim() ?: ""
        return parseDateTime(datePart, startTimePart)
    }

    fun parseEndTimestamp(dateTime: String): Long {
        val parts = dateTime.split("|")
        val datePart = parts.getOrNull(0)?.trim()?.replace(".", "") ?: return Long.MAX_VALUE
        val timeRange = parts.getOrNull(1)?.trim() ?: ""
        val endTimePart = if (timeRange.contains("-")) {
            timeRange.substringAfter("-").trim()
        } else {
            timeRange
        }
        return parseDateTime(datePart, endTimePart)
    }

    fun isEventEnded(dateTime: String): Boolean {
        val endTs = parseEndTimestamp(dateTime)
        return endTs != Long.MAX_VALUE && endTs <= System.currentTimeMillis()
    }

    fun isStartInPast(dateTime: String): Boolean {
        val startTs = parseStartTimestamp(dateTime)
        return startTs != Long.MAX_VALUE && startTs <= System.currentTimeMillis()
    }

    fun hasTimeConflict(dateTimeA: String, dateTimeB: String): Boolean {
        val startA = parseStartTimestamp(dateTimeA)
        val endA = parseEndTimestamp(dateTimeA)
        val startB = parseStartTimestamp(dateTimeB)
        val endB = parseEndTimestamp(dateTimeB)

        if (startA == Long.MAX_VALUE || endA == Long.MAX_VALUE ||
            startB == Long.MAX_VALUE || endB == Long.MAX_VALUE
        ) {
            return false
        }

        return startA < endB && startB < endA
    }

    private fun parseDateTime(datePart: String, timePart: String): Long {
        val text = if (timePart.isNotEmpty()) "$datePart $timePart" else datePart
        for (pattern in dateTimePatterns) {
            try {
                val formatter = SimpleDateFormat(pattern, Locale.US).apply {
                    isLenient = false
                }
                val parsed = formatter.parse(text)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
                // Try next pattern
            }
        }
        return Long.MAX_VALUE
    }
}