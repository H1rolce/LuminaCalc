package com.luminacalc.android.ui.navigation

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.luminacalc.android.data.LuminaPreferencesRepository
import com.luminacalc.android.data.LuminaTab
import com.luminacalc.android.data.SavedWorkspaceState
import com.luminacalc.android.data.UserSettings
import com.luminacalc.android.feature.notebook.NotebookScreen
import com.luminacalc.android.feature.notebook.NotebookViewModel
import com.luminacalc.android.feature.plotter.PlotterScreen
import com.luminacalc.android.feature.plotter.PlotterViewModel
import com.luminacalc.android.feature.programmer.ProgrammerScreen
import com.luminacalc.android.feature.programmer.ProgrammerViewModel
import com.luminacalc.android.feature.scientific.ScientificScreen
import com.luminacalc.android.feature.scientific.ScientificViewModel
import com.luminacalc.android.ui.haptics.LocalLuminaHaptics
import com.luminacalc.android.ui.i18n.LocalAppStrings
import com.luminacalc.android.ui.i18n.resolveFfiLang
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun LuminaAppRoot(
    settings: UserSettings,
    workspace: SavedWorkspaceState?,
    prefsRepo: LuminaPreferencesRepository,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val haptics = LocalLuminaHaptics.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val notebookVm: NotebookViewModel = viewModel()
    val scientificVm: ScientificViewModel = viewModel()
    val plotterVm: PlotterViewModel = viewModel()
    val programmerVm: ProgrammerViewModel = viewModel()

    val ffiLang = settings.language.resolveFfiLang()

    // Propagate settings into ViewModels
    LaunchedEffect(settings.precision, ffiLang) {
        notebookVm.updateConfig(settings.precision, ffiLang)
        scientificVm.updateConfig(settings.precision, ffiLang)
        plotterVm.updateLanguage(ffiLang)
        programmerVm.updateConfig(settings.precision, ffiLang)
    }

    // One-time restore of saved workspace state once DataStore emits from disk
    LaunchedEffect(workspace != null) {
        val ws = workspace ?: return@LaunchedEffect
        val initialDoc = ws.notebookText ?: strings.nbDefaultDoc
        notebookVm.initIfNeeded(initialDoc, settings.precision, ffiLang)
        scientificVm.restoreAngleUnit(ws.sciAngleUnitCode)
        programmerVm.restoreIfNeeded(ws.progRawBits, ws.progWidthBits, ws.progSigned)
        plotterVm.restoreSnapIfNeeded(ws.plotSnapEnabled)
    }

    val notebookState by notebookVm.uiState.collectAsStateWithLifecycle()
    val scientificState by scientificVm.uiState.collectAsStateWithLifecycle()
    val plotterState by plotterVm.uiState.collectAsStateWithLifecycle()
    val plotterViewport by plotterVm.viewport.collectAsStateWithLifecycle()
    val programmerState by programmerVm.uiState.collectAsStateWithLifecycle()

    // Debounced persistence of Notebook text only after initial load
    LaunchedEffect(notebookState.text, notebookState.isInitialized) {
        if (!notebookState.isInitialized) return@LaunchedEffect
        delay(600)
        prefsRepo.saveNotebookText(notebookState.text)
    }

    var showSettings by rememberSaveable { mutableStateOf(false) }

    fun copyToClipboard(text: String, label: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("LuminaCalc", text))
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(
                message = "${strings.copied}: $label",
                duration = SnackbarDuration.Short,
            )
        }
    }

    val currentTitle = when (settings.activeTab) {
        LuminaTab.NOTEBOOK -> strings.tabNotebook
        LuminaTab.SCIENTIFIC -> strings.tabScientific
        LuminaTab.PLOTTER -> strings.tabPlotter
        LuminaTab.PROGRAMMER -> strings.tabProgrammer
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            CompactTopBar(
                title = currentTitle,
                settingsContentDescription = strings.settingsTitle,
                onOpenSettings = {
                    haptics.tap()
                    showSettings = true
                },
            )
        },
        bottomBar = {
            CompactNavigationBar(
                activeTab = settings.activeTab,
                notebookLabel = strings.tabNotebook,
                scientificLabel = strings.tabScientific,
                plotterLabel = strings.tabPlotter,
                programmerLabel = strings.tabProgrammer,
                onSelectTab = { tab ->
                    if (settings.activeTab != tab) {
                        haptics.tap()
                        scope.launch { prefsRepo.setActiveTab(tab) }
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        ) {
            when (settings.activeTab) {
                LuminaTab.NOTEBOOK -> NotebookScreen(
                    state = notebookState,
                    onTextChange = notebookVm::onTextChange,
                    onLoadExamples = { notebookVm.loadDocument(strings.nbDefaultDoc) },
                    onClear = notebookVm::clear,
                    onCopy = ::copyToClipboard,
                    onSendToPlotter = { expr ->
                        plotterVm.addExpression(expr)
                        scope.launch { prefsRepo.setActiveTab(LuminaTab.PLOTTER) }
                    },
                )
                LuminaTab.SCIENTIFIC -> ScientificScreen(
                    state = scientificState,
                    viewModel = scientificVm,
                    onAnglePersisted = { code ->
                        scope.launch { prefsRepo.saveSciAngleUnit(code) }
                    },
                    onCopy = ::copyToClipboard,
                    onSendToNotebook = { expr ->
                        notebookVm.appendLine(expr)
                        scope.launch { prefsRepo.setActiveTab(LuminaTab.NOTEBOOK) }
                    },
                )
                LuminaTab.PLOTTER -> PlotterScreen(
                    state = plotterState,
                    viewport = plotterViewport,
                    viewModel = plotterVm,
                    onSnapPersisted = { enabled ->
                        scope.launch { prefsRepo.savePlotSnapEnabled(enabled) }
                    },
                    onCopyCoords = { coords -> copyToClipboard(coords, coords) },
                )
                LuminaTab.PROGRAMMER -> ProgrammerScreen(
                    state = programmerState,
                    viewModel = programmerVm,
                    onStatePersisted = { raw, width, signed ->
                        scope.launch { prefsRepo.saveProgrammerState(raw, width, signed) }
                    },
                    onCopy = ::copyToClipboard,
                    onSendToNotebook = { line ->
                        notebookVm.appendLine(line)
                        scope.launch { prefsRepo.setActiveTab(LuminaTab.NOTEBOOK) }
                    },
                )
            }
        }
    }

    if (showSettings) {
        SettingsBottomSheet(
            settings = settings,
            onDismiss = { showSettings = false },
            onThemeModeChange = { mode -> scope.launch { prefsRepo.setThemeMode(mode) } },
            onDynamicColorChange = { enabled -> scope.launch { prefsRepo.setDynamicColor(enabled) } },
            onHapticsChange = { enabled -> scope.launch { prefsRepo.setHapticsEnabled(enabled) } },
            onLanguageChange = { lang -> scope.launch { prefsRepo.setLanguage(lang) } },
            onPrecisionChange = { prec -> scope.launch { prefsRepo.setPrecision(prec) } },
        )
    }
}

@Composable
private fun CompactTopBar(
    title: String,
    settingsContentDescription: String,
    onOpenSettings: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.statusBars.union(
                        WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal),
                    ),
                )
                .height(46.dp)
                .padding(horizontal = 4.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.Center),
            )
            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .size(42.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = settingsContentDescription,
                )
            }
        }
    }
}

@Composable
private fun CompactNavigationBar(
    activeTab: LuminaTab,
    notebookLabel: String,
    scientificLabel: String,
    plotterLabel: String,
    programmerLabel: String,
    onSelectTab: (LuminaTab) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        color = scheme.surfaceContainer,
        tonalElevation = 3.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.navigationBars.union(
                        WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal),
                    ),
                )
                .height(60.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CompactNavItem(
                selected = activeTab == LuminaTab.NOTEBOOK,
                icon = Icons.Outlined.Description,
                label = notebookLabel,
                onClick = { onSelectTab(LuminaTab.NOTEBOOK) },
                modifier = Modifier.weight(1f),
            )
            CompactNavItem(
                selected = activeTab == LuminaTab.SCIENTIFIC,
                icon = Icons.Outlined.Calculate,
                label = scientificLabel,
                onClick = { onSelectTab(LuminaTab.SCIENTIFIC) },
                modifier = Modifier.weight(1f),
            )
            CompactNavItem(
                selected = activeTab == LuminaTab.PLOTTER,
                icon = Icons.AutoMirrored.Outlined.ShowChart,
                label = plotterLabel,
                onClick = { onSelectTab(LuminaTab.PLOTTER) },
                modifier = Modifier.weight(1f),
            )
            CompactNavItem(
                selected = activeTab == LuminaTab.PROGRAMMER,
                icon = Icons.Outlined.Memory,
                label = programmerLabel,
                onClick = { onSelectTab(LuminaTab.PROGRAMMER) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun CompactNavItem(
    selected: Boolean,
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(14.dp))
            .selectable(
                selected = selected,
                role = Role.Tab,
                onClick = onClick,
            ),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(width = 56.dp, height = 28.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (selected) scheme.secondaryContainer else Color.Transparent),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
                modifier = Modifier.size(21.dp),
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = if (selected) scheme.onSurface else scheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
