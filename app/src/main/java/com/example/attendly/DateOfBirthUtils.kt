package com.example.attendly

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

object DateOfBirthUtils {

    private const val DOB_PATTERN = "MMM. d, yyyy"

    fun formatDob(year: Int, month: Int, day: Int): String {
        val cal = Calendar.getInstance().apply {
            set(year, month, day)
        }
        return SimpleDateFormat(DOB_PATTERN, Locale.US).format(cal.time)
    }

    fun parseDob(dob: String): Calendar? {
        if (dob.isBlank()) return null
        val cleaned = dob.trim().replace(".", "")
        return try {
            val sdf = SimpleDateFormat("MMM d, yyyy", Locale.US).apply {
                isLenient = false
            }
            val date = sdf.parse(cleaned) ?: return null
            Calendar.getInstance().apply { time = date }
        } catch (_: Exception) {
            null
        }
    }

    fun calculateAge(dob: String): Int? {
        val birthCal = parseDob(dob) ?: return null
        val today = Calendar.getInstance()

        if (birthCal.after(today)) return null

        var age = today.get(Calendar.YEAR) - birthCal.get(Calendar.YEAR)
        val hasHadBirthdayThisYear =
            today.get(Calendar.MONTH) > birthCal.get(Calendar.MONTH) ||
                    (today.get(Calendar.MONTH) == birthCal.get(Calendar.MONTH) &&
                            today.get(Calendar.DAY_OF_MONTH) >= birthCal.get(Calendar.DAY_OF_MONTH))

        if (!hasHadBirthdayThisYear) {
            age--
        }
        return age
    }

    fun isValidDob(dob: String): Boolean {
        val age = calculateAge(dob) ?: return false
        return age in 1..120
    }
}