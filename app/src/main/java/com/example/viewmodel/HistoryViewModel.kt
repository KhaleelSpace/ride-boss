package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.database.RideHistoryEntity
import com.example.model.WeeklySummaryData
import com.example.repository.RideHistoryRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class HistoryFilterChip(val label: String) {
    ALL("All"),
    ACCEPTED("Accepted"),
    REJECTED("Rejected"),
    SKIPPED("Skipped"),
    IGNORED("Ignored"),
    RAPIDO("Rapido"),
    UBER("Uber"),
    OLA("Ola")
}

class HistoryViewModel(
    private val historyRepository: RideHistoryRepository
) : ViewModel() {

    private val _selectedChip = MutableStateFlow(HistoryFilterChip.ALL)
    val selectedChip: StateFlow<HistoryFilterChip> = _selectedChip.asStateFlow()

    val weeklySummary: StateFlow<WeeklySummaryData> = historyRepository.weeklySummary
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), WeeklySummaryData())

    val filteredHistory: StateFlow<List<RideHistoryEntity>> = combine(
        historyRepository.historyList,
        _selectedChip
    ) { list, chip ->
        when (chip) {
            HistoryFilterChip.ALL -> list
            HistoryFilterChip.ACCEPTED -> list.filter { it.decision.startsWith("ACCEPT", ignoreCase = true) }
            HistoryFilterChip.REJECTED -> list.filter {
                val d = it.decision.trim()
                (d.equals("REJECTED", ignoreCase = true) || d.equals("RAPIDO REJECTED", ignoreCase = true) || d.equals("MANUAL REJECTED", ignoreCase = true)) &&
                !d.contains("FAIL", ignoreCase = true) &&
                !d.contains("FILTER", ignoreCase = true)
            }
            HistoryFilterChip.SKIPPED -> list.filter { it.decision.startsWith("SKIP", ignoreCase = true) }
            HistoryFilterChip.IGNORED -> list.filter {
                val d = it.decision.trim()
                d.startsWith("IGNORE", ignoreCase = true) ||
                d.equals("FILTERED", ignoreCase = true) ||
                d.contains("FILTER", ignoreCase = true) ||
                d.contains("FAIL", ignoreCase = true)
            }
            HistoryFilterChip.RAPIDO -> list.filter { it.platform.equals("RAPIDO", ignoreCase = true) }
            HistoryFilterChip.UBER -> list.filter { it.platform.equals("UBER", ignoreCase = true) }
            HistoryFilterChip.OLA -> list.filter { it.platform.equals("OLA", ignoreCase = true) }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun selectFilterChip(chip: HistoryFilterChip) {
        _selectedChip.value = chip
    }

    fun clearHistory(context: android.content.Context? = null) {
        viewModelScope.launch {
            historyRepository.clearHistory(context)
        }
    }
}
