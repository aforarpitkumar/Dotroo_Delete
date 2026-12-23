package com.dotroo.delete

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.dotroo.delete.data.ThemeMode
import com.dotroo.delete.ui.AppRoot
import com.dotroo.delete.ui.MainViewModel
import com.dotroo.delete.ui.theme.DotrooTheme
import com.dotroo.delete.work.Notifier
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private var openQueue by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        splash.setKeepOnScreenCondition { vm.settings.value == null }
        enableEdgeToEdge()
        openQueue = intent?.getStringExtra(Notifier.EXTRA_QUEUE)

        // Privacy: optionally hide the app from screenshots and the recent-apps thumbnail.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                vm.settings.collect { s ->
                    if (s?.hidePreviews == true) window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
        }

        setContent {
            val settings by vm.settings.collectAsStateWithLifecycle()
            DotrooTheme(settings?.theme ?: ThemeMode.SYSTEM) {
                AppRoot(vm, openQueue) { openQueue = null }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openQueue = intent.getStringExtra(Notifier.EXTRA_QUEUE)
    }

    override fun onResume() {
        super.onResume()
        vm.onResume()
    }
}
