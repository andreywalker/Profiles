package com.example.profiles.domain

import java.time.LocalDate
import java.time.MonthDay
import java.time.temporal.ChronoUnit

object Birthdays {

    /** Reminders are sent this many days before a birthday. */
    val REMINDER_DAYS = listOf(30, 15, 7)

    fun ageOf(birthDate: LocalDate, today: LocalDate = LocalDate.now()): Int =
        ChronoUnit.YEARS.between(birthDate, today).toInt().coerceAtLeast(0)

    /** The birthday in a given year. 29 February becomes 28 February in other years. */
    fun inYear(birthDate: LocalDate, year: Int): LocalDate {
        val md = MonthDay.from(birthDate)
        return if (md.isValidYear(year)) md.atYear(year) else LocalDate.of(year, 2, 28)
    }

    /** Today or the next birthday after today. */
    fun next(birthDate: LocalDate, today: LocalDate = LocalDate.now()): LocalDate {
        val thisYear = inYear(birthDate, today.year)
        return if (thisYear.isBefore(today)) inYear(birthDate, today.year + 1) else thisYear
    }

    fun daysUntil(birthDate: LocalDate, today: LocalDate = LocalDate.now()): Int =
        ChronoUnit.DAYS.between(today, next(birthDate, today)).toInt()

    /**
     * Which reminder is due when the birthday is [days] away: 30 for 16–30 days, 15 for 8–15, 7 for 0–7.
     * A range instead of the exact day, so a reminder isn't lost when the phone was off that day.
     * The log of sent reminders makes sure each one is sent only once.
     */
    fun dueReminder(days: Int): Int? {
        val sorted = REMINDER_DAYS.sortedDescending()
        sorted.forEachIndexed { i, d ->
            val lower = sorted.getOrNull(i + 1) ?: -1
            if (days in (lower + 1)..d) return d
        }
        return null
    }
}
