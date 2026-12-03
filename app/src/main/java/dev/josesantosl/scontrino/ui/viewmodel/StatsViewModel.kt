package dev.josesantosl.scontrino.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.josesantosl.scontrino.data.model.Receipt
import dev.josesantosl.scontrino.data.model.StoreSpending
import dev.josesantosl.scontrino.data.model.TopCategorySpending
import dev.josesantosl.scontrino.data.model.TopProductSpending
import dev.josesantosl.scontrino.data.repository.ItemRepository
import dev.josesantosl.scontrino.data.repository.ReceiptRepository
import dev.josesantosl.scontrino.data.settings.SettingsRepository
import dev.josesantosl.scontrino.ui.components.Dates
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.Calendar

enum class TimePeriod {
    THIS_MONTH,
    THREE_MONTHS,
    THIS_YEAR
}

/** Collapsible cards of the statistics screen. Names are persisted: don't rename them. */
enum class StatsCard {
    TOTAL,
    STORES,
    EVOLUTION,
    TOP
}

enum class TopMode {
    BY_PRODUCT,
    BY_CATEGORY
}

data class DailySpendingPoint(
    val label: String,
    val amount: Double
)

data class StatsState(
    val selectedPeriod: TimePeriod = TimePeriod.THIS_MONTH,
    val topMode: TopMode = TopMode.BY_PRODUCT,
    val totalSpent: Double = 0.0,
    val totalPreviousPeriodSpent: Double = 0.0,
    val percentageChange: Double? = null,
    val storeSpendings: List<StoreSpending> = emptyList(),
    val dailySpendings: List<DailySpendingPoint> = emptyList(),
    val topProducts: List<TopProductSpending> = emptyList(),
    val topCategories: List<TopCategorySpending> = emptyList(),
    val isLoading: Boolean = false,
    val totalThisMonth: Double = 0.0,
    val totalLastMonth: Double = 0.0
)

class StatsViewModel(
    private val receiptRepository: ReceiptRepository,
    private val itemRepository: ItemRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    private val _stats = MutableStateFlow(StatsState())
    val stats: StateFlow<StatsState> = _stats

    /** Collapsed cards, persisted: some totals are better not seen again. */
    val collapsedCards: StateFlow<Set<String>> = settingsRepository.collapsedStatsCards

    fun toggleCard(card: StatsCard) =
        settingsRepository.setStatsCardCollapsed(card.name, card.name !in collapsedCards.value)

    init {
        loadStats(TimePeriod.THIS_MONTH)
    }

    fun selectPeriod(period: TimePeriod) {
        if (_stats.value.selectedPeriod != period) {
            loadStats(period)
        }
    }

    fun selectTopMode(mode: TopMode) {
        _stats.value = _stats.value.copy(topMode = mode)
    }

    fun loadStats(period: TimePeriod = _stats.value.selectedPeriod) {
        viewModelScope.launch {
            _stats.value = _stats.value.copy(selectedPeriod = period, isLoading = true)

            val (start, end) = getPeriodRange(period)
            val (prevStart, prevEnd) = getPreviousPeriodRange(period)

            val currentTotal = receiptRepository.getTotalSpentInRange(start, end) ?: 0.0
            val prevTotal = receiptRepository.getTotalSpentInRange(prevStart, prevEnd) ?: 0.0

            val percentageChange = if (prevTotal > 0.0) {
                ((currentTotal - prevTotal) / prevTotal) * 100.0
            } else null

            val stores = receiptRepository.getStoreSpendingInRange(start, end)
            val topProducts = itemRepository.getTopProductsSpendingInRange(start, end)
            val topCategories = itemRepository.getTopCategoriesSpendingInRange(start, end)

            val receipts = receiptRepository.getReceiptsInRangeAsc(start, end)
            val dailyPoints = aggregateSpendingPoints(receipts, period)

            _stats.value = StatsState(
                selectedPeriod = period,
                topMode = _stats.value.topMode,
                totalSpent = currentTotal,
                totalPreviousPeriodSpent = prevTotal,
                percentageChange = percentageChange,
                storeSpendings = stores,
                dailySpendings = dailyPoints,
                topProducts = topProducts,
                topCategories = topCategories,
                isLoading = false,
                totalThisMonth = currentTotal,
                totalLastMonth = prevTotal
            )
        }
    }

    private fun getPeriodRange(period: TimePeriod): Pair<Long, Long> {
        val cal = Calendar.getInstance()
        val end = cal.timeInMillis

        val start = when (period) {
            TimePeriod.THIS_MONTH -> {
                cal.set(Calendar.DAY_OF_MONTH, 1)
                cal.set(Calendar.HOUR_OF_DAY, 0)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                cal.timeInMillis
            }
            TimePeriod.THREE_MONTHS -> {
                cal.add(Calendar.MONTH, -2)
                cal.set(Calendar.DAY_OF_MONTH, 1)
                cal.set(Calendar.HOUR_OF_DAY, 0)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                cal.timeInMillis
            }
            TimePeriod.THIS_YEAR -> {
                cal.set(Calendar.DAY_OF_YEAR, 1)
                cal.set(Calendar.HOUR_OF_DAY, 0)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                cal.timeInMillis
            }
        }
        return Pair(start, end)
    }

    private fun getPreviousPeriodRange(period: TimePeriod): Pair<Long, Long> {
        val (startCurrent, endCurrent) = getPeriodRange(period)
        val duration = endCurrent - startCurrent
        val prevEnd = startCurrent - 1
        val prevStart = prevEnd - duration
        return Pair(prevStart, prevEnd)
    }

    private fun aggregateSpendingPoints(receipts: List<Receipt>, period: TimePeriod): List<DailySpendingPoint> {
        if (receipts.isEmpty()) return emptyList()

        val label: (Long) -> String = when (period) {
            TimePeriod.THIS_MONTH, TimePeriod.THREE_MONTHS -> Dates::dayMonth
            TimePeriod.THIS_YEAR -> Dates::month
        }

        val grouped = receipts.groupBy { receipt -> label(receipt.date) }

        return grouped.map { (label, list) ->
            DailySpendingPoint(label = label, amount = list.sumOf { it.total })
        }
    }
}
