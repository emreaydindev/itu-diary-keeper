@file:OptIn(ExperimentalForeignApi::class)

package com.emreaydindev.itudiary

import com.emreaydindev.itudiary.data.AppGraph
import com.emreaydindev.itudiary.data.ITU_ZONE
import com.emreaydindev.itudiary.data.Lecture
import com.emreaydindev.itudiary.data.Reminder
import com.emreaydindev.itudiary.data.ReminderScheduler
import com.emreaydindev.itudiary.data.confirmLecture
import com.emreaydindev.itudiary.data.istanbulInstant
import com.emreaydindev.itudiary.data.key
import com.emreaydindev.itudiary.resources.Res
import com.emreaydindev.itudiary.resources.notify_yes
import com.emreaydindev.itudiary.ui.question
import com.emreaydindev.itudiary.ui.text
import kotlin.coroutines.resume
import kotlin.time.Clock
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.number
import org.jetbrains.compose.resources.getString
import platform.Foundation.NSDateComponents
import platform.Foundation.NSTimeZone
import platform.Foundation.NSUserDefaults
import platform.Foundation.timeZoneWithName
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNCalendarNotificationTrigger
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotification
import platform.UserNotifications.UNNotificationAction
import platform.UserNotifications.UNNotificationActionOptionNone
import platform.UserNotifications.UNNotificationCategory
import platform.UserNotifications.UNNotificationCategoryOptionNone
import platform.UserNotifications.UNNotificationPresentationOptionBanner
import platform.UserNotifications.UNNotificationPresentationOptionSound
import platform.UserNotifications.UNNotificationPresentationOptions
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationResponse
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNTimeIntervalNotificationTrigger
import platform.UserNotifications.UNUserNotificationCenter
import platform.UserNotifications.UNUserNotificationCenterDelegateProtocol
import platform.darwin.NSObject

private const val REMINDER = "reminder:"
private const val QUESTION = "question:"
private const val QUESTION_CATEGORY = "check-in"
private const val YES = "yes"
private const val ASK_TIMES = "question-times"
private const val DAY_SECONDS = 86_400

/** iOS keeps at most 64 pending notifications per app; a few stay free for check-in questions. */
private const val MAX_REMINDERS = 54

class IosReminders(private val graph: () -> AppGraph) : ReminderScheduler {
    private val center = UNUserNotificationCenter.currentNotificationCenter()
    // iOS wants the answer to a tapped notification on the main thread.
    private val scope = CoroutineScope(Dispatchers.Main)
    private val delegate = Delegate()

    /** Receives taps on the Yes button, also when iOS starts the app just for that. */
    fun listen() {
        center.delegate = delegate
        scope.launch {
            // Read the text before the call, not inside it. Otherwise YES is turned into an NSString first, iOS
            // frees that while this waits for the text, and the app crashes.
            val title = getString(Res.string.notify_yes)
            val yes = UNNotificationAction.actionWithIdentifier(YES, title, UNNotificationActionOptionNone)
            val category = UNNotificationCategory.categoryWithIdentifier(QUESTION_CATEGORY, listOf(yes), emptyList<Any>(), UNNotificationCategoryOptionNone)
            center.setNotificationCategories(setOf(category))
        }
    }

    override suspend fun requestPermission(): Boolean = suspendCancellableCoroutine { waiting ->
        center.requestAuthorizationWithOptions(UNAuthorizationOptionAlert or UNAuthorizationOptionSound) { granted, _ ->
            if (waiting.isActive) waiting.resume(granted)
        }
    }

    override suspend fun schedule(reminders: List<Reminder>) {
        removePending(REMINDER)
        for (reminder in reminders.take(MAX_REMINDERS)) {
            val text = reminder.text()
            val content = UNMutableNotificationContent().apply {
                setTitle(text.title)
                setBody(text.body)
                setSound(UNNotificationSound.defaultSound)
            }
            add(REMINDER + reminder.id, content, reminder.at)
        }
    }

    /** Asks "Are you in ...?" at [at], or right away if that has come. Each class is asked about once. */
    suspend fun ask(building: String, lecture: Lecture, at: LocalDateTime) {
        val id = "$QUESTION$building:${lecture.key}"
        val now = Clock.System.now().epochSeconds
        if (askTimes()[id]?.let { it <= now } == true) return
        saveAskTimes(askTimes().filterValues { it > now - DAY_SECONDS } + (id to at.istanbulInstant().epochSeconds))
        val text = lecture.question()
        val content = UNMutableNotificationContent().apply {
            setTitle(text.title)
            setBody(text.body)
            setSound(UNNotificationSound.defaultSound)
            setCategoryIdentifier(QUESTION_CATEGORY)
            setUserInfo(mapOf<Any?, Any?>("lecture" to lecture.key))
        }
        add(id, content, at)
    }

    /** Takes back questions not shown yet, for one building or for all. */
    suspend fun withdrawQuestions(building: String? = null) {
        val withdrawn = removePending(if (building == null) QUESTION else "$QUESTION$building:")
        saveAskTimes(askTimes() - withdrawn.toSet())
    }

    /** When each question was or will be shown, in epoch seconds. Survives iOS closing the app. */
    private fun askTimes(): Map<String, Long> =
        NSUserDefaults.standardUserDefaults.dictionaryForKey(ASK_TIMES).orEmpty().entries
            .mapNotNull { (id, time) -> (id as? String)?.let { key -> (time as? Number)?.let { key to it.toLong() } } }.toMap()

    private fun saveAskTimes(times: Map<String, Long>) =
        NSUserDefaults.standardUserDefaults.setObject(times.toMap<Any?, Any?>(), ASK_TIMES)

    private fun add(id: String, content: UNMutableNotificationContent, at: LocalDateTime) {
        val wait = (at.istanbulInstant() - Clock.System.now()).inWholeSeconds
        val trigger = if (wait < 5) {
            UNTimeIntervalNotificationTrigger.triggerWithTimeInterval(1.0, false)
        } else {
            val parts = NSDateComponents().apply {
                setTimeZone(NSTimeZone.timeZoneWithName(ITU_ZONE.id))
                setYear(at.year.toLong())
                setMonth(at.month.number.toLong())
                setDay(at.day.toLong())
                setHour(at.hour.toLong())
                setMinute(at.minute.toLong())
            }
            UNCalendarNotificationTrigger.triggerWithDateMatchingComponents(parts, false)
        }
        center.addNotificationRequest(UNNotificationRequest.requestWithIdentifier(id, content, trigger), null)
    }

    private suspend fun removePending(prefix: String): List<String> {
        val ids = suspendCancellableCoroutine<List<String>> { waiting ->
            center.getPendingNotificationRequestsWithCompletionHandler { requests ->
                waiting.resume(requests.orEmpty().mapNotNull { (it as? UNNotificationRequest)?.identifier }.filter { it.startsWith(prefix) })
            }
        }
        center.removePendingNotificationRequestsWithIdentifiers(ids)
        return ids
    }

    private inner class Delegate : NSObject(), UNUserNotificationCenterDelegateProtocol {
        override fun userNotificationCenter(
            center: UNUserNotificationCenter,
            didReceiveNotificationResponse: UNNotificationResponse,
            withCompletionHandler: () -> Unit,
        ) {
            val lecture = didReceiveNotificationResponse.notification.request.content.userInfo["lecture"] as? String
            if (didReceiveNotificationResponse.actionIdentifier != YES || lecture == null) return withCompletionHandler()
            scope.launch {
                try {
                    graph().repository.update { it.confirmLecture(lecture) }
                } finally {
                    withCompletionHandler()
                }
            }
        }

        override fun userNotificationCenter(
            center: UNUserNotificationCenter,
            willPresentNotification: UNNotification,
            withCompletionHandler: (UNNotificationPresentationOptions) -> Unit,
        ) = withCompletionHandler(UNNotificationPresentationOptionBanner or UNNotificationPresentationOptionSound)
    }
}
