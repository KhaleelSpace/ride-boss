package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.database.RideHistoryEntity
import com.example.model.WeeklySummaryData
import com.example.model.RideHistoryOutcome
import com.example.model.classifyRideHistoryOutcome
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
    FILTERED("Filtered"),
    NOT_CONFIRMED("Not Confirmed"),
    SKIPPED("Skipped"),
    RAPIDO("Rapido"),
    UBER("Uber"),
    OLA("Ola")
}

class HistoryViewModel(
    private val historyRepository: RideHistoryRepository
) : ViewModel() {

    private val _selectedChip = MutableStateFlow(HistoryFilterChip.ALL)
    val selectedChip: StateFlow<HistoryFilterChip> = _selectedChip.asStateFlow()

    /** Full local history for read-only insights; does not alter the selected History filter. */
    val allHistory: StateFlow<List<RideHistoryEntity>> = historyRepository.historyList
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val weeklySummary: StateFlow<WeeklySummaryData> = historyRepository.weeklySummary
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), WeeklySummaryData())

    val filteredHistory: StateFlow<List<RideHistoryEntity>> = combine(
        historyRepository.historyList,
        _selectedChip
    ) { list, chip ->
        when (chip) {
            HistoryFilterChip.ALL -> list
            HistoryFilterChip.ACCEPTED -> list.filter {
                classifyRideHistoryOutcome(it.decision, it.decisionReason) == RideHistoryOutcome.ACCEPTED
            }
            HistoryFilterChip.FILTERED -> list.filter {
                classifyRideHistoryOutcome(it.decision, it.decisionReason) == RideHistoryOutcome.FILTERED
            }
            HistoryFilterChip.NOT_CONFIRMED -> list.filter {
                classifyRideHistoryOutcome(it.decision, it.decisionReason) == RideHistoryOutcome.NOT_CONFIRMED
            }
            HistoryFilterChip.SKIPPED -> list.filter {
                classifyRideHistoryOutcome(it.decision, it.decisionReason) == RideHistoryOutcome.SKIPPED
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
