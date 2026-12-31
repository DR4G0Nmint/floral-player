package com.dragon.floral

import com.dragon.floral.data.Loc
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dragon.floral.data.UpdateManager
import com.dragon.floral.ui.FloralApp
import com.dragon.floral.ui.FloralTheme

class MainActivity : ComponentActivity() {

    private var isAppInitialized by mutableStateOf(alreadyInitialized)

    companion object {
        @Volatile
        private var alreadyInitialized: Boolean = false
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            isAppInitialized = true
            alreadyInitialized = true
        }
        enableEdgeToEdge()
        applyFullscreen()
        Loc.init(this)

        // Hand over to the Compose mask splash right away: the system splash
        // must not fade the logo; the flower mask does the reveal.
        splashScreen.setOnExitAnimationListener { splashView ->
            splashView.remove()
        }

        // Check for updates in the background. This never downloads or
        // installs anything; it only offers the update on Home and Settings.
        lifecycleScope.launch(Dispatchers.IO) {
            UpdateManager.checkForUpdate(this@MainActivity)
        }

        setContent {
            FloralTheme {
                FloralApp(
                    isAppInitialized = isAppInitialized,
                    onAppInitialized = {
                        alreadyInitialized = true
                        isAppInitialized = true
                    },
                )
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyFullscreen()
    }

    private fun applyFullscreen() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }
}
