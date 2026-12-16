package edu.gcp.schedule.data.jw

import android.content.Context
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.*
import edu.gcp.schedule.R
import edu.gcp.schedule.SubpageActivity
import edu.gcp.schedule.SubpageScreen
import edu.gcp.schedule.data.prefs.*
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

object ExamReminderScheduler {
    fun ensure(context: Context) {
        val manager = WorkManager.getInstance(context)
        manager.enqueueUniquePeriodicWork("exam_reminders", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<ExamReminderWorker>(6, TimeUnit.HOURS).build())
        manager.enqueueUniqueWork("exam_reminders_now", ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<ExamReminderWorker>().build())
    }

    suspend fun check(context: Context) {
        val store = CampusInfoStore(context)
        val old = store.messages.first().map { it.id }.toSet()
        val now = LocalDateTime.now()
        for (exam in store.exams.first()) {
            val date = runCatching { LocalDate.parse(exam.date) }.getOrNull() ?: continue
            if (date != now.toLocalDate() && date != now.toLocalDate().plusDays(1)) continue
            if (date == now.toLocalDate() && runCatching { now.toLocalTime().isAfter(java.time.LocalTime.parse(exam.end)) }.getOrDefault(false)) continue
            val id = "exam-${exam.name}-${exam.date}-${exam.start}-${now.toLocalDate()}"
            if (id in old) continue
            val title = "${if (date == now.toLocalDate()) "今天" else "明天"}考试 · ${exam.name}"
            val body = "${exam.date} ${exam.start}–${exam.end} · ${exam.room.ifBlank { "地点待公布" }}"
            store.post(CampusMessage(id, title, body, "EXAMS"))
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel("exam_reminders", "考试提醒", NotificationManager.IMPORTANCE_DEFAULT))
            val notification = NotificationCompat.Builder(context, "exam_reminders").setSmallIcon(R.drawable.ic_stat_bell)
                .setContentTitle(title).setContentText(body).setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(context, 5100,
                    SubpageActivity.intent(context, SubpageScreen.INBOX), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)).build()
            runCatching { NotificationManagerCompat.from(context).notify(id.hashCode(), notification) }
        }
    }
}

class ExamReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        ExamReminderScheduler.check(applicationContext)
        Result.success()
    } catch (e: kotlinx.coroutines.CancellationException) { throw e
    } catch (e: Exception) { Result.retry() }
}
