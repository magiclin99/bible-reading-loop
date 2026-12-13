package io.github.magiclin99.bibleloop

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import io.github.magiclin99.bibleloop.ui.AppRoot
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import io.github.magiclin99.bibleloop.ui.theme.BibleTheme
import io.github.magiclin99.bibleloop.ui.theme.ReaderStyle

class MainActivity : ComponentActivity() {
    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    // 回到 App 時拉一次雲端（另一台可能讀過了）；離開時把還沒送出的變更送掉
    override fun onStart() { super.onStart(); (application as BibleApp).state.sync.onForeground() }
    override fun onStop() { super.onStop(); (application as BibleApp).state.sync.onBackground() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = (application as BibleApp).state
        setContent {
            val theme by app.prefs.theme.collectAsState()
            val scale by app.prefs.textScale.collectAsState()
            val lineHeight by app.prefs.lineHeight.collectAsState()
            val serif by app.prefs.serif.collectAsState()
            val style = ReaderStyle(18.sp * scale, lineHeight, if (serif) FontFamily.Serif else FontFamily.Default)
            BibleTheme(theme, style) {
                AppRoot(app, requestNotifications = {
                    // 背景朗讀的通知列控制要通知權限（Android 13+）；第一次按朗讀時才問
                    if (Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                })
            }
        }
    }
}
