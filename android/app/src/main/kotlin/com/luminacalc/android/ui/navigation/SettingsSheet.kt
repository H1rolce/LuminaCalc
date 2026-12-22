package com.luminacalc.android.ui.navigation

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luminacalc.android.data.UserSettings
import com.luminacalc.android.ui.haptics.LocalLuminaHaptics
import com.luminacalc.android.ui.i18n.AppLanguage
import com.luminacalc.android.ui.i18n.LocalAppStrings
import com.luminacalc.android.ui.theme.ThemeMode
import com.luminacalc.android.ui.theme.monoTabularStyle
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsBottomSheet(
    settings: UserSettings,
    onDismiss: () -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onHapticsChange: (Boolean) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onPrecisionChange: (Int) -> Unit,
) {
    val strings = LocalAppStrings.current
    val haptics = LocalLuminaHaptics.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = strings.settingsTitle,
                style = MaterialTheme.typography.headlineSmall,
            )

            // Theme selector
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = strings.settingsTheme,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val themeOptions = listOf(
                    ThemeMode.SYSTEM to strings.themeSystem,
                    ThemeMode.DARK to strings.themeDark,
                    ThemeMode.LIGHT to strings.themeLight,
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    themeOptions.forEachIndexed { index, (mode, label) ->
                        SegmentedButton(
                            selected = settings.themeMode == mode,
                            onClick = {
                                if (settings.themeMode != mode) {
                                    haptics.toggle(mode == ThemeMode.DARK)
                                    onThemeModeChange(mode)
                                }
                            },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = themeOptions.size,
                            ),
                        ) {
                            Text(text = label, maxLines = 1)
                        }
                    }
                }
            }

            // Dynamic Color (Android 12+)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = strings.settingsDynamicColor,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            text = strings.settingsDynamicColorDesc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = settings.dynamicColor,
                        onCheckedChange = { checked ->
                            haptics.toggle(checked)
                            onDynamicColorChange(checked)
                        },
                    )
                }
            }

            // Haptic feedback toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = strings.settingsHaptics,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        text = strings.settingsHapticsDesc,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = settings.hapticsEnabled,
                    onCheckedChange = { checked ->
                        if (checked) {
                            // Emit confirmation immediately when enabling
                            onHapticsChange(true)
                        } else {
                            haptics.toggle(false)
                            onHapticsChange(false)
                        }
                    },
                )
            }

            HorizontalDivider()

            // Language selector
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = strings.settingsLanguage,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val langOptions = listOf(
                    AppLanguage.SYSTEM to strings.langSystem,
                    AppLanguage.RU to "Русский",
                    AppLanguage.EN to "English",
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    langOptions.forEachIndexed { index, (lang, label) ->
                        SegmentedButton(
                            selected = settings.language == lang,
                            onClick = {
                                if (settings.language != lang) {
                                    haptics.toggle(true)
                                    onLanguageChange(lang)
                                }
                            },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = langOptions.size,
                            ),
                        ) {
                            Text(text = label, maxLines = 1)
                        }
                    }
                }
            }

            // Precision slider
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                var lastTickValue by remember { mutableIntStateOf(settings.precision) }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = strings.settingsPrecision,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = settings.precision.toString(),
                        style = monoTabularStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Slider(
                    value = settings.precision.toFloat(),
                    onValueChange = { raw ->
                        val rounded = raw.roundToInt().coerceIn(1, 15)
                        if (rounded != lastTickValue) {
                            lastTickValue = rounded
                            haptics.tick()
                            onPrecisionChange(rounded)
                        }
                    },
                    valueRange = 1f..15f,
                    steps = 13,
                )
            }

            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}
