package com.example.myapplication

import android.content.Intent
import android.os.Bundle
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.example.myapplication.api_service.RetrofitClient
import com.example.myapplication.navigation.AppNavigation
import com.example.myapplication.notifications.AlertWatchService
import com.example.myapplication.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {
    /** Screen to open because a notification was tapped. */
    private var openRoute by mutableStateOf<String?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openRoute = intent.getStringExtra(AlertWatchService.EXTRA_ROUTE)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        RetrofitClient.init(this)
        // Only for a new tap: after a rotation the screen is already open, and Recents hands over
        // the old notification again.
        val fromRecents = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (savedInstanceState == null && !fromRecents) openRoute = intent.getStringExtra(AlertWatchService.EXTRA_ROUTE)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    AppNavigation(
                        openRoute = openRoute,
                        onRouteOpened = { openRoute = null }
                    )
                }
            }
        }
    }
}
