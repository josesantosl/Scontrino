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
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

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
    /** 0 = the period holding today, -1 = the one before... (see StatsPeriods). */
    val periodOffset: Int = 0,
    /** First and last day (UTC midnight) of the period shown, for its name. */
    val periodStart: Long = 0L,
    val periodEnd: Long = 0L,
    /** False on the period of the first receipt (or with no receipts). */
    val canGoBack: Boolean = false,
    val topMode: TopMode = TopMode.BY_PRODUCT,
    val totalSpent: Double = 0.0,
    val totalPreviousPeriodSpent: Double = 0.0,
    val percentageChange: Double? = null,
    val storeSpendings: List<StoreSpending> = emptyList(),
    val dailySpendings: List<DailySpendingPoint> = emptyList(),
    val topProducts: List<TopProductSpending> = emptyList(),
    val topCategories: List<TopCategorySpending> = emptyList(),
    val isLoading: Boolean = false,
    /** True once something was loaded: later reloads keep showing it instead of a spinner. */
    val isLoaded: Boolean = false,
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

    /** Change against the previous period shown as money (true) or as a percentage. */
    val changeAsAmount: StateFlow<Boolean> = settingsRepository.statsChangeAsAmount

    fun toggleChangeAsAmount() = settingsRepository.setStatsChangeAsAmount(!changeAsAmount.value)

    private var loadJob: Job? = null

    init {
        loadStats(TimePeriod.THIS_MONTH)
    }

    /** Switching between month / three months / year goes back to the current period. */
    fun selectPeriod(period: TimePeriod) {
        if (_stats.value.selectedPeriod != period) {
            loadStats(period, offset = 0)
        }
    }

    fun showPreviousPeriod() {
        val state = _stats.value
        if (state.canGoBack) loadStats(offset = state.periodOffset - 1)
    }

    fun showNextPeriod() {
        val state = _stats.value
        if (state.periodOffset < 0) loadStats(offset = state.periodOffset + 1)
    }

    fun selectTopMode(mode: TopMode) {
        _stats.value = _stats.value.copy(topMode = mode)
    }

    fun loadStats(
        period: TimePeriod = _stats.value.selectedPeriod,
        offset: Int = _stats.value.periodOffset,
    ) {
        // Quick swipes: only the last period asked for may land in the state.
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val (todayMonth, todayStart) = StatsPeriods.today()
            val firstOffset = receiptRepository.firstDate()
                ?.let { StatsPeriods.offsetOf(period, it, todayMonth) }
                ?.coerceAtMost(0)
                ?: 0
            // Receipts may have been deleted since: never stay before the first one.
            val shownOffset = offset.coerceIn(firstOffset, 0)
            val (start, end) = StatsPeriods.range(period, shownOffset, todayMonth)

            // The period's name changes at once; the figures follow when loaded.
            _stats.value = _stats.value.copy(
                selectedPeriod = period,
                periodOffset = shownOffset,
                periodStart = start,
                periodEnd = end,
                canGoBack = shownOffset > firstOffset,
                isLoading = true
            )

            val (prevStart, prevEnd) = StatsPeriods.previousRange(period, shownOffset, todayMonth, todayStart)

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
                periodOffset = shownOffset,
                periodStart = start,
                periodEnd = end,
                canGoBack = shownOffset > firstOffset,
                topMode = _stats.value.topMode,
                totalSpent = currentTotal,
                totalPreviousPeriodSpent = prevTotal,
                percentageChange = percentageChange,
                storeSpendings = stores,
                dailySpendings = dailyPoints,
                topProducts = topProducts,
                topCategories = topCategories,
                isLoading = false,
                isLoaded = true,
                totalThisMonth = currentTotal,
                totalLastMonth = prevTotal
            )
        }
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
