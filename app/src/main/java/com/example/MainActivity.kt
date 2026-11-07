package com.example

import android.os.Bundle
import android.os.Build
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.ui.navigation.RideBossNavGraph
import com.example.ui.theme.RideBossTheme
import com.example.viewmodel.AreasViewModel
import com.example.viewmodel.FiltersViewModel
import com.example.viewmodel.HistoryViewModel
import com.example.viewmodel.RideBossViewModel

class MainActivity : ComponentActivity() {

    companion object {
        private const val STARTUP_TAG = "RideBossStartup"
    }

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
                    appViewModel.userDataSyncRepository,
                    appViewModel.preferencesRepository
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
        try {
            super.onCreate(savedInstanceState)
            Log.i(
                STARTUP_TAG,
                "MAIN_ACTIVITY_CREATE manufacturer=${Build.MANUFACTURER} model=${Build.MODEL} " +
                    "sdk=${Build.VERSION.SDK_INT} version=${BuildConfig.VERSION_NAME}(${BuildConfig.VERSION_CODE})"
            )
            com.example.service.RideOverlayManager.getInstance().attachContext(applicationContext)
            enableEdgeToEdge()
            setContent {
                RideBossTheme {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        RideBossNavGraph(
                            appViewModel = appViewModel,
                            filtersViewModel = filtersViewModel,
                            areasViewModel = areasViewModel,
                            historyViewModel = historyViewModel
                        )
                    }
                }
            }
            Log.i(STARTUP_TAG, "MAIN_ACTIVITY_CONTENT_SET")
        } catch (error: Throwable) {
            Log.e(STARTUP_TAG, "MAIN_ACTIVITY_ON_CREATE_FAILED", error)
            throw error
        }
    }

    override fun onResume() {
        super.onResume()
        appViewModel.onAppForegrounded()
    }
}
