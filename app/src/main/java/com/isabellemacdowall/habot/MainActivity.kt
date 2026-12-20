package com.isabellemacdowall.habot

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.isabellemacdowall.habot.ui.CelestialTheme
import com.isabellemacdowall.habot.ui.SettingsScreen
import com.isabellemacdowall.habot.ui.ArrangeScreen
import com.isabellemacdowall.habot.ui.TodayScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    /** Bumped whenever stored data changes, so the screens read it again. */
    private var rev = mutableIntStateOf(0)

    private val askPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        Scheduler.scheduleAll(this)
        bump()
    }

    fun bump() {
        rev.intValue++
        Widgets.updateAll(this)
    }

    fun requestCalendar() = askPermissions.launch(arrayOf(Manifest.permission.READ_CALENDAR))
    fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= 33) askPermissions.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
    }

    fun refreshFeeds(done: (Int) -> Unit = {}) {
        lifecycleScope.launch {
            val n = withContext(Dispatchers.IO) { Calendars.refreshFeeds(applicationContext) }
            bump()
            done(n)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!Store.flag(this, "asked_permissions")) {
            Store.setFlag(this, "asked_permissions")
            val perms = mutableListOf(Manifest.permission.READ_CALENDAR)
            if (Build.VERSION.SDK_INT >= 33) perms += Manifest.permission.POST_NOTIFICATIONS
            askPermissions.launch(perms.toTypedArray())
        }
        setContent {
            val r by rev
            val s = remember(r) { Store.settings(this) }
            val dark = when (s.appearance) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
            var screen by remember { mutableStateOf("today") }
            CelestialTheme(dark) {
                BackHandler(enabled = screen != "today") { screen = "today" }
                when (screen) {
                    "settings" -> SettingsScreen(this, r, onBack = { screen = "today" })
                    "arrange" -> ArrangeScreen(this, r, onBack = { screen = "today" })
                    else -> TodayScreen(this, r, onSettings = { screen = "settings" }, onArrange = { screen = "arrange" })
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        bump()
        refreshFeeds()
    }
}
