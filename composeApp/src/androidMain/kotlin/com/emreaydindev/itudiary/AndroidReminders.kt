package com.emreaydindev.itudiary

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.emreaydindev.itudiary.data.Lecture
import com.emreaydindev.itudiary.data.Reminder
import com.emreaydindev.itudiary.data.ReminderScheduler
import com.emreaydindev.itudiary.data.confirmLecture
import com.emreaydindev.itudiary.data.istanbulInstant
import com.emreaydindev.itudiary.data.key
import com.emreaydindev.itudiary.resources.Res
import com.emreaydindev.itudiary.resources.channel_attendance
import com.emreaydindev.itudiary.resources.channel_deadlines
import com.emreaydindev.itudiary.resources.notify_yes
import com.emreaydindev.itudiary.ui.question
import com.emreaydindev.itudiary.ui.text
import java.util.concurrent.TimeUnit
import kotlin.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDateTime
import org.jetbrains.compose.resources.getString

private const val CHANNEL_ATTENDANCE = "attendance"
private const val CHANNEL_DEADLINES = "deadlines"
private const val TAG_REMINDER = "reminder"

/** Milliseconds from now, for WorkManager's initial delay. */
internal fun delayUntil(at: LocalDateTime): Long =
    (at.istanbulInstant() - Clock.System.now()).inWholeMilliseconds.coerceAtLeast(0)

fun createNotificationChannels(context: Context) {
    val (attendance, deadlines) = runBlocking { getString(Res.string.channel_attendance) to getString(Res.string.channel_deadlines) }
    context.getSystemService(NotificationManager::class.java).createNotificationChannels(
        listOf(
            NotificationChannel(CHANNEL_ATTENDANCE, attendance, NotificationManager.IMPORTANCE_HIGH),
            NotificationChannel(CHANNEL_DEADLINES, deadlines, NotificationManager.IMPORTANCE_HIGH),
        ),
    )
}

/** Each reminder is one WorkManager job, which survives restarts and needs no exact-alarm permission. */
class AndroidReminders(private val context: Context) : ReminderScheduler {

    override suspend fun requestPermission(): Boolean {
        val allowed = { NotificationManagerCompat.from(context).areNotificationsEnabled() }
        if (!allowed() && Build.VERSION.SDK_INT >= 33) MainActivity.open?.askFor(Manifest.permission.POST_NOTIFICATIONS)
        return allowed()
    }

    override suspend fun schedule(reminders: List<Reminder>) {
        val work = WorkManager.getInstance(context)
        // Android may run jobs late. One that is already due is still wanted, so only future ones are replaced.
        val now = Clock.System.now().toEpochMilliseconds()
        work.getWorkInfosByTagFlow(TAG_REMINDER).first()
            .filter { it.state == WorkInfo.State.ENQUEUED && it.nextScheduleTimeMillis > now }
            .forEach { work.cancelWorkById(it.id) }
        for (reminder in reminders) {
            val text = reminder.text()
            val request = OneTimeWorkRequestBuilder<ReminderWorker>()
                .setInitialDelay(delayUntil(reminder.at), TimeUnit.MILLISECONDS)
                .setInputData(
                    workDataOf(
                        "id" to reminder.id,
                        "title" to text.title,
                        "body" to text.body,
                        "channel" to if (reminder is Reminder.Morning) CHANNEL_ATTENDANCE else CHANNEL_DEADLINES,
                    ),
                )
                .addTag(TAG_REMINDER)
                .build()
            work.enqueueUniqueWork(reminder.id, ExistingWorkPolicy.REPLACE, request)
        }
    }
}

class ReminderWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val id = inputData.getString("id") ?: return Result.failure()
        val builder = baseNotification(applicationContext, inputData.getString("channel") ?: CHANNEL_DEADLINES)
            .setContentTitle(inputData.getString("title"))
            .setContentText(inputData.getString("body"))
        notify(applicationContext, id, builder)
        return Result.success()
    }
}

/** Once a day: fetch news from ITU if signed in, and plan the following weeks' notifications. */
class RefreshWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val graph = applicationContext.graph
        val settings = graph.repository.load().settings
        // A failed sync is shown the next time the user syncs; the notifications still need planning.
        if (settings.username != null && !settings.signInNeeded) graph.sync.sync()
        graph.refreshSchedules()
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "refresh",
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<RefreshWorker>(24, TimeUnit.HOURS).setInitialDelay(6, TimeUnit.HOURS).build(),
            )
        }
    }
}

suspend fun askAboutLecture(context: Context, lecture: Lecture) {
    val text = lecture.question()
    val confirm = Intent(context, ConfirmAttendanceReceiver::class.java)
        // The data makes the intent unique per lecture, so one button can't answer for another class.
        .setData(Uri.fromParts("lecture", lecture.key, null))
    val pending = PendingIntent.getBroadcast(context, 0, confirm, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val builder = baseNotification(context, CHANNEL_ATTENDANCE)
        .setContentTitle(text.title)
        .setContentText(text.body)
        .addAction(0, getString(Res.string.notify_yes), pending)
    notify(context, lecture.key, builder)
}

/** The Yes button. Records attendance without opening the app. */
class ConfirmAttendanceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val key = intent.data?.schemeSpecificPart ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                context.graph.repository.update { it.confirmLecture(key) }
                NotificationManagerCompat.from(context).cancel(key, 0)
            } finally {
                pending.finish()
            }
        }
    }
}

private fun baseNotification(context: Context, channel: String) = NotificationCompat.Builder(context, channel)
    .setSmallIcon(R.drawable.ic_notification)
    .setColor(0xFFF6B93B.toInt())
    .setAutoCancel(true)
    .setContentIntent(
        PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE,
        ),
    )

private fun notify(context: Context, tag: String, builder: NotificationCompat.Builder) {
    val manager = NotificationManagerCompat.from(context)
    if (!manager.areNotificationsEnabled()) return
    try {
        manager.notify(tag, 0, builder.build())
    } catch (_: SecurityException) {
        // The permission was withdrawn between the check and here.
    }
}
