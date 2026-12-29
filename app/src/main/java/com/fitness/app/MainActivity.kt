package com.fitness.app

import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.compose.foundation.isSystemInDarkTheme
import com.fitness.app.ui.theme.isDark
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fitness.app.data.prefs.ThemeMode
import com.fitness.app.ui.nav.FitnessRootScreen
import com.fitness.app.ui.theme.FitnessTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repo = (application as FitnessApp).repository
        setContent {
            val themeMode by repo.settings.themeMode
                .collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)
            val dark = themeMode.isDark(isSystemInDarkTheme())
            LaunchedEffect(dark) {
                val bars = SystemBarStyle.auto(0, 0) { dark }
                enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
            }
            FitnessTheme(themeMode) {
                var ready by remember { mutableStateOf(false) }
                var failed by remember { mutableStateOf(false) }
                LaunchedEffect(repo) {
                    try {
                        withContext(Dispatchers.IO) { repo.database.openHelper.writableDatabase }
                        ready = true
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        android.util.Log.e("FitnessDatabase", "Cannot open diary database", error)
                        failed = true
                    }
                }
                if (ready) {
                    Box(Modifier.fillMaxSize().testTag(if (dark) "theme_dark" else "theme_light")) {
                        FitnessRootScreen(repo)
                    }
                }
                else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (failed) Text("无法打开本地记录。已保留原始数据库，请勿卸载应用。")
                    else CircularProgressIndicator()
                }
            }
        }
    }
}
