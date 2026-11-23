package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.ui.navigation.RideBossNavGraph
import com.example.ui.theme.RideBossTheme
import com.example.viewmodel.AreasViewModel
import com.example.viewmodel.FiltersViewModel
import com.example.viewmodel.HistoryViewModel
import com.example.viewmodel.RideBossViewModel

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
            val accountDataReady by appViewModel.accountDataReady.collectAsState()
            val syncWarning by appViewModel.userDataSyncWarning.collectAsState()
            val darkTheme = when (themeMode) {
                "LIGHT" -> false
                "DARK" -> true
                else -> isSystemInDarkTheme()
            }
            RideBossTheme(darkTheme = darkTheme) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    if (accountDataReady) {
                        RideBossNavGraph(
                            appViewModel = appViewModel,
                            filtersViewModel = filtersViewModel,
                            areasViewModel = areasViewModel,
                            historyViewModel = historyViewModel,
                            themeMode = themeMode,
                            onThemeModeChanged = appViewModel::setThemeMode
                        )
                    } else {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(24.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "Preparing your Ride Boss account settings",
                                style = androidx.compose.material3.MaterialTheme.typography.titleLarge
                            )
                            Text(
                                text = syncWarning
                                    ?: "Separating this account's settings before opening the app. Your other account's local settings will not be shown here.",
                                modifier = Modifier.padding(top = 12.dp),
                                style = androidx.compose.material3.MaterialTheme.typography.bodyMedium
                            )
                            Button(
                                onClick = appViewModel::retryUserDataSync,
                                modifier = Modifier.padding(top = 20.dp)
                            ) {
                                Text("RETRY SETTINGS SYNC")
                            }
                            Button(
                                onClick = appViewModel::signOut,
                                modifier = Modifier.padding(top = 8.dp)
                            ) {
                                Text("SIGN OUT")
                            }
                        }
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
