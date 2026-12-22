package com.luminacalc.android

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luminacalc.android.data.LuminaPreferencesRepository
import com.luminacalc.android.data.UserSettings
import com.luminacalc.android.ui.haptics.ProvideLuminaHaptics
import com.luminacalc.android.ui.i18n.ProvideAppStrings
import com.luminacalc.android.ui.navigation.LuminaAppRoot
import com.luminacalc.android.ui.theme.LuminaCalcTheme
import com.luminacalc.android.ui.theme.isDarkThemeActive

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val prefsRepo = remember { LuminaPreferencesRepository(applicationContext) }
            val settings by prefsRepo.settingsFlow.collectAsStateWithLifecycle(initialValue = UserSettings())
            val workspace by prefsRepo.workspaceFlow.collectAsStateWithLifecycle(initialValue = null)

            val darkTheme = isDarkThemeActive(settings.themeMode)
            DisposableEffect(darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                )
                onDispose {}
            }

            LuminaCalcTheme(
                themeMode = settings.themeMode,
                dynamicColor = settings.dynamicColor,
            ) {
                ProvideAppStrings(language = settings.language) {
                    ProvideLuminaHaptics(enabled = settings.hapticsEnabled) {
                        LuminaAppRoot(
                            settings = settings,
                            workspace = workspace,
                            prefsRepo = prefsRepo,
                        )
                    }
                }
            }
        }
    }
}
