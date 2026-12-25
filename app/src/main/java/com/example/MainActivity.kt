package com.example

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.Surface
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.ui.navigation.RideBossNavGraph
import com.example.ui.theme.RideBossTheme
import com.example.viewmodel.AreasViewModel
import com.example.viewmodel.FiltersViewModel
import com.example.viewmodel.HistoryViewModel
import com.example.viewmodel.RideBossViewModel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val appViewModel: RideBossViewModel by viewModels()

    private val filtersViewModel: FiltersViewModel by viewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return FiltersViewModel(
                    appViewModel.preferencesRepository,
                    appViewModel.userDataSyncRepository
                ) as T
            }
        }
    }

    private val areasViewModel: AreasViewModel by viewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return AreasViewModel(
                    appViewModel.areaRepository,
                    applicationContext,
                    appViewModel.userDataSyncRepository
                ) as T
            }
        }
    }

    private val historyViewModel: HistoryViewModel by viewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return HistoryViewModel(appViewModel.historyRepository) as T
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.example.service.RideOverlayManager.getInstance().attachContext(applicationContext)
        enableEdgeToEdge()
        setContent {
            val themeMode by appViewModel.preferencesRepository.themeMode.collectAsState(initial = "SYSTEM")
            // Fail closed during DataStore's first read so an opted-in user never briefly exposes a recent-app preview.
            val hideRecentsPreview by appViewModel.preferencesRepository.hideRecentsPreviewEnabled.collectAsState(initial = true)
            SideEffect {
                // The status bar sits on a dedicated forest-green surface in every tab.
                // Force light system icons so time, signal, battery and notifications stay legible.
                WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    setRecentsScreenshotEnabled(!hideRecentsPreview)
                }
            }
            val themeScope = rememberCoroutineScope()
            val darkTheme = when (themeMode) {
                "LIGHT" -> false
                "DARK" -> true
                else -> isSystemInDarkTheme()
            }
            RideBossTheme(darkTheme = darkTheme) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        RideBossNavGraph(
                        appViewModel = appViewModel,
                        filtersViewModel = filtersViewModel,
                        areasViewModel = areasViewModel,
                        historyViewModel = historyViewModel,
                        themeMode = themeMode,
                        onThemeModeChanged = { mode ->
                            themeScope.launch { appViewModel.preferencesRepository.setThemeMode(mode) }
                        }
                        )
                        // Draw only behind the Android status bar; page backgrounds remain unchanged.
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .height(WindowInsets.statusBars.asPaddingValues().calculateTopPadding())
                                .background(Color(0xFF173D30))
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        appViewModel.onAppForegrounded()
    }
}
