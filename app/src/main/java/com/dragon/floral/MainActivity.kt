package com.dragon.floral

import android.os.Bundle
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.PathInterpolator
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dragon.floral.playback.ForegroundState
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

        splashScreen.setOnExitAnimationListener { splashView ->
            if (isAppInitialized) {
                splashView.iconView.animate()
                    .rotationBy(72f)
                    .scaleX(4.2f)
                    .scaleY(4.2f)
                    .alpha(0f)
                    .setDuration(420L)
                    .setInterpolator(PathInterpolator(0.76f, 0f, 0.24f, 1f))
                    .start()
                splashView.view.animate()
                    .alpha(0f)
                    .setDuration(360L)
                    .setStartDelay(80L)
                    .withEndAction { splashView.remove() }
                    .start()
            } else {
                splashView.remove()
            }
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

    override fun onStart() {
        super.onStart()
        ForegroundState.update(true)
    }

    override fun onStop() {
        ForegroundState.update(false)
        super.onStop()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyFullscreen()
    }

    private fun applyFullscreen() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }
}
