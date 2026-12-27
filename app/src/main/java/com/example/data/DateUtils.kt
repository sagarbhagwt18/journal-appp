package com.example.data

import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class YearMonthKey(val year: Int, val monthZeroBased: Int) {
    fun plusMonths(delta: Int): YearMonthKey {
        val cal = Calendar.getInstance().apply {
            clear()
            set(year, monthZeroBased, 1)
            add(Calendar.MONTH, delta)
        }
        return YearMonthKey(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH))
    }

    fun formatMonthYear(): String {
        val cal = Calendar.getInstance().apply {
            clear()
            set(year, monthZeroBased, 1)
        }
        return SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(cal.time)
    }

    fun prefix(): String = String.format(Locale.US, "%04d-%02d", year, monthZeroBased + 1)

    fun daysInMonth(): Int {
        val cal = Calendar.getInstance().apply {
            clear()
            set(year, monthZeroBased, 1)
        }
        return cal.getActualMaximum(Calendar.DAY_OF_MONTH)
    }

    /** 0 = Sunday, 1 = Monday, ..., 6 = Saturday */
    fun firstDayOfWeekOffset(): Int {
        val cal = Calendar.getInstance().apply {
            clear()
            set(year, monthZeroBased, 1)
        }
        return (cal.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY).coerceIn(0, 6)
    }

    fun dateKeyForDay(day: Int): String =
        String.format(Locale.US, "%04d-%02d-%02d", year, monthZeroBased + 1, day)

    companion object {
        fun current(): YearMonthKey {
            val cal = Calendar.getInstance()
            return YearMonthKey(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH))
        }
    }
}

object DateUtils {
    private val keyFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    fun todayKey(): String = keyFormat.format(Date())

    fun greetingPrefix(): String {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when {
            hour < 12 -> "Good morning"
            hour < 17 -> "Good afternoon"
            else -> "Good evening"
        }
    }

    fun formatLongToday(): String =
        SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.getDefault()).format(Date())

    fun formatDateKeyFull(dateKey: String): String = try {
        val parsed = keyFormat.parse(dateKey) ?: return dateKey
        SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.getDefault()).format(parsed)
    } catch (_: Exception) {
        dateKey
    }

    fun formatDateKeyShort(dateKey: String): String = try {
        val parsed = keyFormat.parse(dateKey) ?: return dateKey
        SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(parsed)
    } catch (_: Exception) {
        dateKey
    }

    fun formatTimestamp(timestamp: Timestamp?): String {
        val date = timestamp?.toDate() ?: return "Just now"
        return SimpleDateFormat("MMM d, yyyy · h:mm a", Locale.getDefault()).format(date)
    }
}
