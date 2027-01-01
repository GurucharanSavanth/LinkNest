package com.linknest.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.linknest.app.shortcut.ShortcutPublisher
import com.linknest.app.startup.DeferredStartupCoordinator
import com.linknest.core.data.worker.refreshHomeWidgets
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var shortcutPublisher: ShortcutPublisher

    @Inject
    lateinit var deferredStartupCoordinator: DeferredStartupCoordinator

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        // Recents replays the intent of a finished task; a share or widget link must not run a second time.
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) {
            intent = Intent(this, MainActivity::class.java)
        }
        deferredStartupCoordinator.start()
        if (savedInstanceState == null) shortcutPublisher.reportActivation(intent)
        setContent {
            LinkNestApp()
        }
    }

    override fun onNewIntent(intent: Intent) {
        setIntent(intent)
        shortcutPublisher.reportActivation(intent)
        // Navigation can copy this intent into a new task while delivering its listeners.
        super.onNewIntent(intent)
    }

    override fun onStop() {
        super.onStop()
        // Most changes happen on screen; a restore and the icon worker refresh the widgets themselves.
        refreshHomeWidgets(this)
    }
}
