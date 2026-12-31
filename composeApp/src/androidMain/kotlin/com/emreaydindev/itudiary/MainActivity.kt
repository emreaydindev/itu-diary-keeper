package com.emreaydindev.itudiary

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import com.emreaydindev.itudiary.ui.App
import java.lang.ref.WeakReference
import kotlinx.coroutines.CompletableDeferred

class MainActivity : ComponentActivity() {
    private var permissionAnswer: CompletableDeferred<Unit>? = null
    private var documentAnswer: CompletableDeferred<Uri?>? = null

    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permissionAnswer?.complete(Unit)
    }
    private val document = registerForActivityResult(ActivityResultContracts.OpenDocument()) { documentAnswer?.complete(it) }

    override fun onCreate(savedInstanceState: Bundle?) {
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        super.onCreate(savedInstanceState)
        current = WeakReference(this)
        setContent { App(graph) }
    }

    override fun onDestroy() {
        // Nobody is left to answer; don't leave a caller waiting.
        permissionAnswer?.complete(Unit)
        documentAnswer?.complete(null)
        super.onDestroy()
    }

    suspend fun askFor(vararg names: String) {
        permissionAnswer?.complete(Unit)
        CompletableDeferred<Unit>().also { permissionAnswer = it; permissions.launch(arrayOf(*names)) }.await()
    }

    suspend fun pickDocument(): Uri? {
        documentAnswer?.complete(null)
        return CompletableDeferred<Uri?>().also { documentAnswer = it; document.launch(arrayOf("*/*")) }.await()
    }

    companion object {
        private var current = WeakReference<MainActivity>(null)

        /** The open screen, needed to ask for permissions and files. */
        val open: MainActivity? get() = current.get()?.takeIf { !it.isDestroyed }
    }
}
