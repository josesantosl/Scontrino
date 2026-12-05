package dev.josesantosl.scontrino.ui.viewmodel

import dev.josesantosl.scontrino.data.repository.ItemRepository
import dev.josesantosl.scontrino.data.repository.ReceiptRepository
import dev.josesantosl.scontrino.data.settings.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.*

@OptIn(ExperimentalCoroutinesApi::class)
class StatsViewModelTest {

    private val receiptRepository: ReceiptRepository = mock()
    private val itemRepository: ItemRepository = mock()
    private val settingsRepository: SettingsRepository = mock {
        on { collapsedStatsCards } doReturn MutableStateFlow(emptySet())
        on { statsChangeAsAmount } doReturn MutableStateFlow(false)
    }
    private lateinit var viewModel: StatsViewModel

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() = runTest {
        Dispatchers.setMain(testDispatcher)

        whenever(receiptRepository.firstDate()).thenReturn(null)
        whenever(receiptRepository.getTotalSpentInRange(any(), any())).thenReturn(0.0)
        whenever(receiptRepository.getStoreSpendingInRange(any(), any())).thenReturn(emptyList())
        whenever(receiptRepository.getReceiptsInRangeAsc(any(), any())).thenReturn(emptyList())
        whenever(itemRepository.getTopProductsSpendingInRange(any(), any())).thenReturn(emptyList())
        whenever(itemRepository.getTopCategoriesSpendingInRange(any(), any())).thenReturn(emptyList())

        viewModel = StatsViewModel(receiptRepository, itemRepository, settingsRepository)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `loadStats updates state with totals from repository`() = runTest {
        whenever(receiptRepository.getTotalSpentInRange(any(), any()))
            .thenReturn(150.0) // This month
            .thenReturn(100.0) // Last month

        viewModel.loadStats()
        advanceUntilIdle()

        val state = viewModel.stats.value
        assertEquals(150.0, state.totalThisMonth, 0.1)
        assertEquals(100.0, state.totalLastMonth, 0.1)
        assertEquals(false, state.isLoading)
    }

    @Test
    fun `previous period stops at the first receipt`() = runTest {
        // First receipt on the 1st of last month.
        val (todayMonth, _) = StatsPeriods.today()
        whenever(receiptRepository.firstDate()).thenReturn(StatsPeriods.monthStart(todayMonth - 1))
        viewModel.loadStats()
        advanceUntilIdle()
        assertEquals(true, viewModel.stats.value.canGoBack)

        viewModel.showPreviousPeriod()
        advanceUntilIdle()
        assertEquals(-1, viewModel.stats.value.periodOffset)
        assertEquals(false, viewModel.stats.value.canGoBack)

        viewModel.showPreviousPeriod()
        advanceUntilIdle()
        assertEquals(-1, viewModel.stats.value.periodOffset)

        viewModel.showNextPeriod()
        advanceUntilIdle()
        assertEquals(0, viewModel.stats.value.periodOffset)
    }

    @Test
    fun `no receipts means nothing to go back to`() = runTest {
        advanceUntilIdle()
        viewModel.showPreviousPeriod()
        advanceUntilIdle()
        assertEquals(0, viewModel.stats.value.periodOffset)
        assertEquals(false, viewModel.stats.value.canGoBack)
    }
}
