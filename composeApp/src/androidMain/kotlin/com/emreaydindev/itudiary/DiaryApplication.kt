package com.emreaydindev.itudiary

import android.app.Application
import android.content.Context
import com.emreaydindev.itudiary.data.AppGraph
import com.emreaydindev.itudiary.data.Platform
import io.ktor.client.engine.okhttp.OkHttp

class DiaryApplication : Application() {
    /** Shared by the activity, the workers and the notification button. */
    val graph: AppGraph by lazy { AppGraph(AndroidPlatform(this)) }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels(this)
        RefreshWorker.schedule(this)
    }
}

val Context.graph: AppGraph get() = (applicationContext as DiaryApplication).graph

class AndroidPlatform(context: Context) : Platform {
    override val files = AndroidFiles(context)
    override val secrets = AndroidSecrets(context)
    override val reminders = AndroidReminders(context)
    override val location = AndroidLocation(context)
    override val documents = AndroidDocuments(context, files)
    override val httpEngine = OkHttp.create()
}
