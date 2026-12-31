package com.emreaydindev.itudiary

import androidx.compose.ui.uikit.OnFocusBehavior
import androidx.compose.ui.window.ComposeUIViewController
import com.emreaydindev.itudiary.data.AppGraph
import com.emreaydindev.itudiary.data.Platform
import com.emreaydindev.itudiary.ui.App
import io.ktor.client.engine.darwin.Darwin
import platform.UIKit.UIViewController

private class IosPlatform(graph: () -> AppGraph) : Platform {
    override val files = IosFiles()
    override val secrets = KeychainSecrets()
    override val reminders = IosReminders(graph)
    override val location = IosLocation(graph)
    override val documents = IosDocuments(files)
    override val httpEngine = Darwin.create()
}

private val graph: AppGraph by lazy { AppGraph(IosPlatform { graph }) }

/**
 * Called from the app delegate at launch, before any screen: iOS may start the app in the background
 * to report an arrival at a building or a tapped Yes button.
 */
fun startApp() {
    (graph.platform.location as IosLocation).listen()
    (graph.platform.reminders as IosReminders).listen()
}

fun mainViewController(): UIViewController = ComposeUIViewController(
    // App already makes room for the keyboard; by default iOS would also push the whole screen up.
    configure = { onFocusBehavior = OnFocusBehavior.DoNothing },
) { App(graph) }
