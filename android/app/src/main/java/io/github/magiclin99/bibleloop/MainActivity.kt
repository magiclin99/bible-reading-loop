package io.github.magiclin99.bibleloop

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import io.github.magiclin99.bibleloop.ui.AppRoot
import io.github.magiclin99.bibleloop.ui.theme.BibleTheme

class MainActivity : ComponentActivity() {
    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = (application as BibleApp).state
        setContent {
            BibleTheme {
                AppRoot(app, requestNotifications = {
                    // 背景朗讀的通知列控制要通知權限（Android 13+）；第一次按朗讀時才問
                    if (Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                })
            }
        }
    }
}
