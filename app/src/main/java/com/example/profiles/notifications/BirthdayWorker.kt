package com.example.profiles.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.profiles.ProfilesApp
import com.example.profiles.R
import com.example.profiles.domain.Birthdays
import com.example.profiles.domain.BuiltIn
import kotlinx.coroutines.CancellationException
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.concurrent.TimeUnit

/**
 * Once a day: birthday reminders 30, 15 and 7 days ahead for the signed-in user's people.
 * Dates are computed on every run, so a changed birth date or a deleted person is picked up
 * automatically; the reminder log (unique per person, birthday and day count) prevents duplicates.
 */
class BirthdayWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as ProfilesApp
        val session = app.data.value ?: return Result.success()
        val repo = session.repository
        val res = app.localizedContext().resources
        val today = LocalDate.now()
        val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(res.configuration.locales[0])
        val groups = repo.getGroups().associateBy { it.id }

        return try {
            for (p in repo.getPeople()) {
                val days = Birthdays.daysUntil(p.birthDate, today)
                val due = Birthdays.dueReminder(days) ?: continue
                val birthday = Birthdays.next(p.birthDate, today)
                val turns = birthday.year - p.birthDate.year

                val title = res.getQuantityString(R.plurals.notif_birthday_title, days, p.fullName, days)
                val lines = buildList {
                    add(res.getString(R.string.notif_birthday_turns, turns, birthday.format(dateFormat)))
                    val group = groups[p.groupId]?.takeIf { !it.isDefault }?.name
                    listOfNotNull(p.subtitle.takeIf { it.isNotBlank() }, group)
                        .takeIf { it.isNotEmpty() }?.let { add(it.joinToString(" · ")) }
                    p.values[BuiltIn.WISHLIST_ID]?.takeIf { it.isNotBlank() }?.let {
                        add(res.getString(R.string.notif_birthday_wishlist, it))
                    }
                }
                val text = lines.joinToString("\n")

                if (repo.logReminder(p.id, birthday, due, title, text)) {
                    NotificationHelper.showBirthday(
                        applicationContext, p.id, "${p.id}-$birthday-$due".hashCode(), title, text
                    )
                }
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    companion object {
        private const val DAILY = "birthday_reminders"
        private const val NOW = "birthday_reminders_now"

        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                DAILY,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<BirthdayWorker>(1, TimeUnit.DAYS).build()
            )
        }

        /** After a birth date changes or a person is added: check right away instead of tomorrow. */
        fun runNow(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                NOW, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<BirthdayWorker>().build()
            )
        }
    }
}
