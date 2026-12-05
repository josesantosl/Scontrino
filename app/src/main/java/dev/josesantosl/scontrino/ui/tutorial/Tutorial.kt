package dev.josesantosl.scontrino.ui.tutorial

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import dev.josesantosl.scontrino.data.settings.SettingsRepository
import java.util.TimeZone

/** The parts of the tutorial, each shown once at its own moment (see RoadMap.org). */
enum class TutorialPhase {
    /** First launch: adding the first receipt. */
    RECEIPT,
    ITEM_EDIT,
    LOYALTY_CARD,
    PRICE_COMPARISON,
    SHOPPING_TIP,
}

/** Steps of [TutorialPhase.RECEIPT], in order. */
enum class ReceiptStep {
    /** Point at the manual entry button. */
    NEW_RECEIPT,
    /** Type the store; the date is only pointed out. */
    STORE_AND_DATE,
    /** Go on by hand or scan the paper receipt. */
    SCAN_OR_HAND,
    /** What the item cards are for. */
    ITEMS,
    /** After a scan: the photo button. */
    PHOTO,
    /** After a scan, tester builds: the button that shares the scan results. */
    SHARE,
}

/** Steps of [TutorialPhase.ITEM_EDIT], in order. */
enum class ItemEditStep {
    /** Long press on the card: an alias. */
    ALIAS,
    /** The weight or volume field. */
    SIZE,
}

/** Steps of [TutorialPhase.LOYALTY_CARD], in order. */
enum class LoyaltyStep {
    /** Point at the wallet in the navigation bar (the app doesn't switch tabs by itself). */
    WALLET_TAB,
    /** Point at the add card button. */
    ADD_CARD,
}

/** Something on screen a coach mark can point at, registered with [tutorialTarget]. */
sealed interface TutorialKey

/** The item card in [row] of the receipt on screen (every card is registered all the time). */
data class ItemCardTarget(val row: Int) : TutorialKey

/** The weight or volume field of the item card in [row]. */
data class ItemSizeTarget(val row: Int) : TutorialKey

/** Elements that appear once on their screen. */
enum class TutorialTarget : TutorialKey {
    NEW_RECEIPT_BUTTON,
    WALLET_TAB,
    ADD_CARD_BUTTON,
    STORE_FIELD,
    DATE_FIELD,
    SCAN_BUTTON,
    FIRST_ITEM,
    PHOTO_BUTTON,
    SHARE_BUTTON,
    COMPARE_CARD,
}

/**
 * Which tutorial phases are pending and where the first one stands. The steps live in memory
 * only: if the app is closed halfway through, the phase starts over next time.
 */
@Stable
class TutorialController(private val settings: SettingsRepository) {

    /** Phases already shown; null until [decide] runs on the first launch. */
    private var seen by mutableStateOf(settings.tutorialSeen.value?.let(::phases))

    private var receiptStep by mutableStateOf(ReceiptStep.NEW_RECEIPT)

    /** Whether the first receipt came from a scan, so its photo button gets a step. */
    private var scanned = false

    /** Whether the store field holds a name, which enables "Next" on its step. */
    var storeTyped by mutableStateOf(false)

    private var itemEditStep by mutableStateOf(ItemEditStep.ALIAS)

    /** Fields of item cards changed by hand, in any receipt (it counts across receipts). */
    private var itemFieldsEdited = 0

    private var itemEditArmed by mutableStateOf(false)

    /** Whether a card was changed by hand in the receipt on screen. */
    private var itemEditedHere by mutableStateOf(false)

    /**
     * The edited card was left for another one. Like closing the keyboard, it shows the
     * item edit phase: done with that card, not in the middle of typing.
     */
    var itemCardLeft by mutableStateOf(false)
        private set

    /** Row of the card the item edit phase points at, in the receipt being typed. */
    var editedItemRow by mutableStateOf(0)
        private set

    private var loyaltyStep by mutableStateOf(LoyaltyStep.WALLET_TAB)

    /**
     * The loyalty card phase waits for a receipt to be left (or the wallet opened), never
     * popping up over a receipt being typed nor right after skipping the first phase.
     */
    private var loyaltyArmed by mutableStateOf(false)

    /**
     * A product group bought in two stores or more, found while Stats is on screen; the
     * price comparison phase points at it.
     */
    private var comparableProduct by mutableStateOf<String?>(null)

    private var useDays by mutableStateOf(settings.useDays.value)

    /** Where each target is drawn, in root coordinates, while it is on screen. */
    internal val targets = mutableStateMapOf<TutorialKey, Rect>()

    fun isPending(phase: TutorialPhase): Boolean = seen?.let { phase !in it } ?: false

    /** Current step of the first phase, or null when it's not running. */
    val activeReceiptStep: ReceiptStep?
        get() = receiptStep.takeIf { isPending(TutorialPhase.RECEIPT) }

    /** Current step of the item edit phase, or null when it's not running. */
    val activeItemEditStep: ItemEditStep?
        get() = itemEditStep.takeIf {
            itemEditArmed && itemEditedHere && isPending(TutorialPhase.ITEM_EDIT) && activeReceiptStep == null
        }

    /** Current step of the loyalty card phase, or null when it's not running. */
    val activeLoyaltyStep: LoyaltyStep?
        get() = loyaltyStep.takeIf {
            loyaltyArmed && isPending(TutorialPhase.LOYALTY_CARD) && !isPending(TutorialPhase.RECEIPT)
        }

    /** The product the price comparison hint names, or null when the hint is not showing. */
    val activeComparisonProduct: String?
        get() = comparableProduct.takeIf {
            isPending(TutorialPhase.PRICE_COMPARISON) && !isPending(TutorialPhase.RECEIPT)
        }

    /**
     * The shopping list tip, a card on top of the receipts list: from the third day the app
     * is used, once the first phase is over.
     */
    val showShoppingTip: Boolean
        get() = useDays >= SHOPPING_TIP_DAY &&
            isPending(TutorialPhase.SHOPPING_TIP) && !isPending(TutorialPhase.RECEIPT)

    /** The app came to the front: counts today as a day of use. */
    fun onAppUsed() {
        val now = System.currentTimeMillis()
        settings.registerUseDay((now + TimeZone.getDefault().getOffset(now)) / DAY_MILLIS)
        useDays = settings.useDays.value
    }

    /**
     * On the very first launch only: an app that already has receipts (an update from a
     * version without the tutorial) skips it.
     */
    suspend fun decide(hasReceipts: suspend () -> Boolean) {
        if (seen == null) save(if (hasReceipts()) TutorialPhase.entries.toSet() else emptySet())
    }

    /** The new receipt screen opened by hand (not from a scan, not editing). */
    fun onNewReceiptOpened() = advance(ReceiptStep.NEW_RECEIPT, ReceiptStep.STORE_AND_DATE)

    /** A store was typed and its field left, or "Next" pressed. */
    fun onStoreEntered() = advance(ReceiptStep.STORE_AND_DATE, ReceiptStep.SCAN_OR_HAND)

    fun continueByHand() = advance(ReceiptStep.SCAN_OR_HAND, ReceiptStep.ITEMS)

    /** The review of a scan opened: the scan was chosen over typing. */
    fun onScanReviewOpened() {
        if (activeReceiptStep == ReceiptStep.SCAN_OR_HAND) {
            scanned = true
            receiptStep = ReceiptStep.ITEMS
        }
    }

    /**
     * "Got it" on the items (and then on the photo and, in tester builds, on the share
     * button, after a scan).
     */
    fun onItemsExplained() {
        when (activeReceiptStep) {
            ReceiptStep.ITEMS -> if (scanned) receiptStep = ReceiptStep.PHOTO else finish(TutorialPhase.RECEIPT)
            // The share button only exists in tester builds.
            ReceiptStep.PHOTO ->
                if (TutorialTarget.SHARE_BUTTON in targets) receiptStep = ReceiptStep.SHARE
                else finish(TutorialPhase.RECEIPT)
            ReceiptStep.SHARE -> finish(TutorialPhase.RECEIPT)
            else -> Unit
        }
    }

    /** The scan results were shared (tester builds): no need to point at the button. */
    fun onScanShared() {
        if (activeReceiptStep == ReceiptStep.SHARE) finish(TutorialPhase.RECEIPT)
    }

    /**
     * A new receipt was saved or left. The first one ends the first phase, halfway or not,
     * and the loyalty card phase comes next.
     */
    fun onReceiptLeft() {
        val step = activeReceiptStep
        if (step != null && step != ReceiptStep.NEW_RECEIPT) finish(TutorialPhase.RECEIPT)
        if (!isPending(TutorialPhase.RECEIPT)) loyaltyArmed = true
    }

    /**
     * A receipt screen (new, scanned or saved) was closed. The count of edits stays, but the
     * item edit phase only shows in a receipt where a card was just changed, never on
     * opening one nobody has touched yet.
     */
    fun onReceiptScreenClosed() {
        if (!isPending(TutorialPhase.ITEM_EDIT)) return
        itemEditedHere = false
        itemCardLeft = false
        itemEditStep = ItemEditStep.ALIAS
        editedItemRow = 0
    }

    /**
     * The wallet was opened: the first phase ends if it was still running, and the loyalty
     * card phase goes straight to the add button.
     */
    fun onWalletOpened() {
        if (isPending(TutorialPhase.RECEIPT)) finish(TutorialPhase.RECEIPT)
        loyaltyStep = LoyaltyStep.ADD_CARD
        loyaltyArmed = true
    }

    /**
     * A field of the card in [row] was changed by hand for the first time (scanned values
     * don't count). The second one starts the item edit phase, so that it doesn't interrupt
     * the very first touch; it points at that card.
     */
    fun onItemFieldEdited(row: Int) {
        if (!isPending(TutorialPhase.ITEM_EDIT)) return
        // Once shown here it stays on its card; until then, the latest card edited.
        if (activeItemEditStep == null) editedItemRow = row
        itemEditedHere = true
        if (!itemEditArmed && ++itemFieldsEdited >= 2) itemEditArmed = true
    }

    /** The card in [row] lost the focus: the user is done with it, for now. */
    fun onItemCardLeft(row: Int) {
        if (activeItemEditStep != null && row == editedItemRow) itemCardLeft = true
    }

    /** "Next" on the alias step, or the alias dialog opened from a card. */
    fun onAliasExplained() {
        if (activeItemEditStep == ItemEditStep.ALIAS) itemEditStep = ItemEditStep.SIZE
    }

    /** "Got it" on the size step, or a size typed. */
    fun onSizeExplained() {
        if (activeItemEditStep == ItemEditStep.SIZE) finish(TutorialPhase.ITEM_EDIT)
    }

    /** The add card dialog was opened: it explains itself, the phase is over. */
    fun onAddCardOpened() {
        if (activeLoyaltyStep == LoyaltyStep.ADD_CARD) finish(TutorialPhase.LOYALTY_CARD)
    }

    /**
     * Stats is on screen and [product] was bought in two stores or more (null: none yet,
     * so the hint waits for a later visit).
     */
    fun onComparableProductFound(product: String?) {
        comparableProduct = product
    }

    /** Stats left: the hint only shows there. */
    fun onStatsLeft() {
        comparableProduct = null
    }

    /** The comparison was opened from the hint: it explains itself, the phase is over. */
    fun onComparisonOpened() {
        if (activeComparisonProduct != null) finish(TutorialPhase.PRICE_COMPARISON)
        comparableProduct = null
    }

    /** "Skip": ends only [phase]; the others still come at their moment. */
    fun skip(phase: TutorialPhase) = finish(phase)

    /** A backup brought receipts in: the app is not new any more. */
    fun markAllSeen() = save(TutorialPhase.entries.toSet())

    /** Everything again from the start (settings, tester builds). */
    fun replay() {
        receiptStep = ReceiptStep.NEW_RECEIPT
        scanned = false
        itemEditStep = ItemEditStep.ALIAS
        itemFieldsEdited = 0
        itemEditArmed = false
        itemEditedHere = false
        itemCardLeft = false
        editedItemRow = 0
        loyaltyStep = LoyaltyStep.WALLET_TAB
        loyaltyArmed = false
        comparableProduct = null
        save(emptySet())
    }

    internal fun place(target: TutorialKey, bounds: Rect) {
        if (bounds.width <= 0f || bounds.height <= 0f) targets.remove(target) else targets[target] = bounds
    }

    internal fun remove(target: TutorialKey) {
        targets.remove(target)
    }

    private fun advance(from: ReceiptStep, to: ReceiptStep) {
        if (activeReceiptStep == from) receiptStep = to
    }

    private fun finish(phase: TutorialPhase) {
        seen?.let { save(it + phase) }
    }

    private fun save(phases: Set<TutorialPhase>) {
        seen = phases
        settings.setTutorialSeen(phases.map { it.name }.toSet())
    }

    private companion object {
        const val SHOPPING_TIP_DAY = 3
        const val DAY_MILLIS = 24 * 60 * 60 * 1000L

        fun phases(names: Set<String>): Set<TutorialPhase> =
            names.mapNotNull { name -> TutorialPhase.entries.find { it.name == name } }.toSet()
    }
}

/** The app's tutorial; null where there is none (previews). */
val LocalTutorial = staticCompositionLocalOf<TutorialController?> { null }

/** Marks this element as [target], so a coach mark can cut a hole around it. */
fun Modifier.tutorialTarget(target: TutorialKey): Modifier = this then TutorialTargetElement(target)

private data class TutorialTargetElement(val target: TutorialKey) : ModifierNodeElement<TutorialTargetNode>() {
    override fun create() = TutorialTargetNode(target)

    override fun update(node: TutorialTargetNode) {
        if (node.target != target) {
            node.controller?.remove(node.target)
            node.target = target
        }
    }
}

private class TutorialTargetNode(var target: TutorialKey) :
    Modifier.Node(), GlobalPositionAwareModifierNode, CompositionLocalConsumerModifierNode {

    var controller: TutorialController? = null

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        val tutorial = currentValueOf(LocalTutorial) ?: return
        controller = tutorial
        tutorial.place(target, coordinates.boundsInRoot())
    }

    override fun onDetach() {
        controller?.remove(target)
        controller = null
    }
}
