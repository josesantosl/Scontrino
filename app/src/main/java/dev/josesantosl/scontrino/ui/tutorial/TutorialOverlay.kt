package dev.josesantosl.scontrino.ui.tutorial

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import android.view.View
import android.view.ViewTreeObserver
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.josesantosl.scontrino.R
import kotlin.math.roundToInt

/**
 * One coach mark: a hole around [targets] (together) with a bubble next to it.
 *
 * @param onHoleTap what a tap inside the hole does; null lets it reach the element itself.
 */
private class Spotlight(
    val targets: List<TutorialKey>,
    val text: String? = null,
    val action: String? = null,
    val onAction: (() -> Unit)? = null,
    val actionEnabled: Boolean = true,
    val onSkip: (() -> Unit)? = null,
    val onHoleTap: (() -> Unit)? = null,
)

private val ScrimColor = Color.Black.copy(alpha = 0.65f)
private val HolePadding = 6.dp
private val HoleCorner = 16.dp
private val BubbleMargin = 16.dp
private val BubbleGap = 12.dp
private val BubbleMaxWidth = 360.dp

/**
 * Draws the coach marks of the current tutorial step over the whole app (navigation bar
 * included). The screen is darkened except around the elements pointed at; touches outside
 * the holes are blocked (a tap there only closes the keyboard), touches inside reach the
 * element unless the coach mark says otherwise. Nothing is drawn while the first element
 * pointed at is not on screen (another tab, the camera...).
 */
@Composable
fun TutorialOverlay(controller: TutorialController, modifier: Modifier = Modifier) {
    val spotlights = receiptSpotlights(controller)
        .ifEmpty { itemEditSpotlights(controller) }
        .ifEmpty { loyaltySpotlights(controller) }
        .ifEmpty { comparisonSpotlights(controller) }
    val density = LocalDensity.current
    val padding = with(density) { HolePadding.toPx() }
    fun hole(spotlight: Spotlight): Rect? {
        val rects = spotlight.targets.map { controller.targets[it] ?: return null }
        return Rect(
            left = rects.minOf { it.left } - padding,
            top = rects.minOf { it.top } - padding,
            right = rects.maxOf { it.right } + padding,
            bottom = rects.maxOf { it.bottom } + padding,
        )
    }
    val main = spotlights.firstOrNull() ?: return
    if (hole(main) == null) return
    val shown = spotlights.mapNotNull { spotlight -> hole(spotlight)?.let { spotlight to it } }
    val holes = shown.map { it.second }
    val focusManager = LocalFocusManager.current
    val corner = with(density) { HoleCorner.toPx() }
    // Bubbles stay above the keyboard and the system navigation bar.
    val bottomInset = WindowInsets.ime.union(WindowInsets.navigationBars).getBottom(density)

    BoxWithConstraints(modifier.fillMaxSize()) {
        Canvas(
            Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        ) {
            drawRect(ScrimColor)
            holes.forEach { hole ->
                drawRoundRect(
                    color = Color.Black,
                    topLeft = hole.topLeft,
                    size = hole.size,
                    cornerRadius = CornerRadius(corner),
                    blendMode = BlendMode.Clear,
                )
            }
        }
        // The darkened parts catch every touch (a tap there closes the keyboard); the holes
        // have nothing on top, so touches there go on to the app underneath.
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        blockedAreas(width, height, holes).forEach { area ->
            Box(
                Modifier
                    .placedAt(area)
                    .pointerInput(Unit) { detectTapGestures { focusManager.clearFocus() } }
            )
        }
        shown.forEach { (spotlight, hole) ->
            spotlight.onHoleTap?.let { onTap ->
                Box(
                    Modifier
                        .placedAt(hole)
                        .clickable(interactionSource = null, indication = null, onClick = onTap)
                )
            }
        }
        shown.forEach { (spotlight, hole) ->
            BubbleNextTo(hole, bottomInset) { Bubble(spotlight) }
        }
    }
}

@Composable
private fun receiptSpotlights(controller: TutorialController): List<Spotlight> {
    val skip = { controller.skip(TutorialPhase.RECEIPT) }
    val gotIt = stringResource(R.string.tutorial_got_it)
    return when (controller.activeReceiptStep) {
        null -> emptyList()
        ReceiptStep.NEW_RECEIPT -> listOf(
            Spotlight(
                listOf(TutorialTarget.NEW_RECEIPT_BUTTON),
                text = stringResource(R.string.tutorial_new_receipt),
                onSkip = skip,
            )
        )
        ReceiptStep.STORE_AND_DATE -> listOf(
            Spotlight(
                listOf(TutorialTarget.STORE_FIELD, TutorialTarget.DATE_FIELD),
                text = stringResource(R.string.tutorial_store_date),
                // Leaving the field moves on too, but few think of the keyboard's Enter.
                action = stringResource(R.string.tutorial_next),
                onAction = controller::onStoreEntered,
                actionEnabled = controller.storeTyped,
                onSkip = skip,
            )
        )
        ReceiptStep.SCAN_OR_HAND -> listOf(
            Spotlight(
                listOf(TutorialTarget.SCAN_BUTTON),
                text = stringResource(R.string.tutorial_scan),
                onSkip = skip,
            ),
            // The empty card: a tap on it means going on by hand, like the button.
            Spotlight(
                listOf(TutorialTarget.FIRST_ITEM),
                action = stringResource(R.string.tutorial_continue_by_hand),
                onAction = controller::continueByHand,
                onHoleTap = controller::continueByHand,
            ),
        )
        ReceiptStep.ITEMS -> listOf(
            Spotlight(
                listOf(TutorialTarget.FIRST_ITEM),
                text = stringResource(R.string.tutorial_items),
                action = gotIt,
                onAction = controller::onItemsExplained,
                onSkip = skip,
                // Read first: the card is only shown, not edited, during this step.
                onHoleTap = {},
            )
        )
        ReceiptStep.PHOTO -> listOf(
            Spotlight(
                listOf(TutorialTarget.PHOTO_BUTTON),
                text = stringResource(R.string.tutorial_photo),
                action = gotIt,
                onAction = controller::onItemsExplained,
                onSkip = skip,
            )
        )
        // Tester builds: a tap on the button shares and ends the phase too.
        ReceiptStep.SHARE -> listOf(
            Spotlight(
                listOf(TutorialTarget.SHARE_BUTTON),
                text = stringResource(R.string.tutorial_share),
                action = gotIt,
                onAction = controller::onItemsExplained,
                onSkip = skip,
            )
        )
    }
}

@Composable
private fun itemEditSpotlights(controller: TutorialController): List<Spotlight> {
    val step = controller.activeItemEditStep ?: return emptyList()
    // Never in the middle of typing: it waits for the keyboard to close or the edited card
    // to be left for another one (then the keyboard is closed for it).
    val keyboardOpen = rememberKeyboardOpen()
    if (keyboardOpen && !controller.itemCardLeft) return emptyList()
    val skip = { controller.skip(TutorialPhase.ITEM_EDIT) }
    return when (step) {
        ItemEditStep.ALIAS -> listOf(
            Spotlight(
                listOf(ItemCardTarget(controller.editedItemRow)),
                text = stringResource(R.string.tutorial_alias),
                action = stringResource(R.string.tutorial_next),
                onAction = controller::onAliasExplained,
                onSkip = skip,
            )
        )
        ItemEditStep.SIZE -> listOf(
            Spotlight(
                listOf(ItemSizeTarget(controller.editedItemRow)),
                text = stringResource(R.string.tutorial_size),
                action = stringResource(R.string.tutorial_got_it),
                onAction = controller::onSizeExplained,
                onSkip = skip,
            )
        )
    }
}

@Composable
private fun loyaltySpotlights(controller: TutorialController): List<Spotlight> {
    val skip = { controller.skip(TutorialPhase.LOYALTY_CARD) }
    return when (controller.activeLoyaltyStep) {
        null -> emptyList()
        LoyaltyStep.WALLET_TAB -> listOf(
            Spotlight(
                listOf(TutorialTarget.WALLET_TAB),
                text = stringResource(R.string.tutorial_wallet_tab),
                onSkip = skip,
            )
        )
        LoyaltyStep.ADD_CARD -> listOf(
            Spotlight(
                listOf(TutorialTarget.ADD_CARD_BUTTON),
                text = stringResource(R.string.tutorial_add_card),
                onSkip = skip,
            )
        )
    }
}

@Composable
private fun comparisonSpotlights(controller: TutorialController): List<Spotlight> {
    val product = controller.activeComparisonProduct ?: return emptyList()
    // A tap on the card opens the comparison with that product (Stats handles it).
    return listOf(
        Spotlight(
            listOf(TutorialTarget.COMPARE_CARD),
            text = stringResource(R.string.tutorial_price_comparison, product),
            onSkip = { controller.skip(TutorialPhase.PRICE_COMPARISON) },
        )
    )
}

@Composable
private fun Bubble(spotlight: Spotlight) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 6.dp,
    ) {
        Column(
            Modifier.padding(
                start = 16.dp,
                end = 8.dp,
                top = if (spotlight.text != null) 16.dp else 4.dp,
                bottom = 4.dp,
            )
        ) {
            spotlight.text?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(end = 8.dp, bottom = 4.dp),
                )
            }
            Row(
                modifier = Modifier.align(Alignment.End),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                spotlight.onSkip?.let { onSkip ->
                    TextButton(onClick = onSkip) { Text(stringResource(R.string.tutorial_skip)) }
                }
                if (spotlight.action != null && spotlight.onAction != null) {
                    TextButton(onClick = spotlight.onAction, enabled = spotlight.actionEnabled) {
                        Text(spotlight.action)
                    }
                }
            }
        }
    }
}

/** Places [content] below [hole] if it fits above the keyboard, otherwise above it. */
@Composable
private fun BubbleNextTo(hole: Rect, bottomInset: Int, content: @Composable () -> Unit) {
    Layout(content = content, modifier = Modifier.fillMaxSize()) { measurables, constraints ->
        val margin = BubbleMargin.roundToPx()
        val gap = BubbleGap.roundToPx()
        val maxWidth = minOf(constraints.maxWidth - 2 * margin, BubbleMaxWidth.roundToPx()).coerceAtLeast(0)
        val bubble = measurables.first().measure(Constraints(maxWidth = maxWidth))
        val below = hole.bottom + gap
        val y = if (below + bubble.height <= constraints.maxHeight - bottomInset - margin) below
        else hole.top - gap - bubble.height
        val maxX = (constraints.maxWidth - margin - bubble.width).coerceAtLeast(margin)
        val x = (hole.center.x - bubble.width / 2f).roundToInt().coerceIn(margin, maxX)
        layout(constraints.maxWidth, constraints.maxHeight) {
            bubble.place(x, y.roundToInt().coerceAtLeast(margin))
        }
    }
}

/**
 * Whether the keyboard is up, asked to the window itself at every layout (opening or closing
 * the keyboard always relays the screen out). Compose's own WindowInsets.isImeVisible can stay
 * stuck on true here after the keyboard closes (the stale keyboard height seen in the new
 * receipt screen), and then the coach mark would wait forever.
 */
@Composable
private fun rememberKeyboardOpen(): Boolean {
    val view = LocalView.current
    var open by remember(view) { mutableStateOf(view.keyboardOpen()) }
    DisposableEffect(view) {
        val listener = ViewTreeObserver.OnGlobalLayoutListener { open = view.keyboardOpen() }
        view.viewTreeObserver.addOnGlobalLayoutListener(listener)
        onDispose { view.viewTreeObserver.removeOnGlobalLayoutListener(listener) }
    }
    return open
}

private fun View.keyboardOpen(): Boolean =
    ViewCompat.getRootWindowInsets(this)?.isVisible(WindowInsetsCompat.Type.ime()) == true

/** Exactly over [rect], given in the overlay's (root) coordinates. */
private fun Modifier.placedAt(rect: Rect): Modifier = this
    .offset { IntOffset(rect.left.roundToInt(), rect.top.roundToInt()) }
    .layout { measurable, _ ->
        val width = rect.width.roundToInt().coerceAtLeast(0)
        val height = rect.height.roundToInt().coerceAtLeast(0)
        val placeable = measurable.measure(Constraints.fixed(width, height))
        layout(width, height) { placeable.place(0, 0) }
    }

/**
 * The rectangles that cover a [width] × [height] area except [holes]: horizontal bands
 * cut at every hole edge, each split around the holes crossing it.
 */
internal fun blockedAreas(width: Float, height: Float, holes: List<Rect>): List<Rect> {
    val edges = (holes.flatMap { listOf(it.top, it.bottom) } + 0f + height)
        .map { it.coerceIn(0f, height) }
        .distinct()
        .sorted()
    return edges.zipWithNext().flatMap { (top, bottom) ->
        val middle = (top + bottom) / 2
        val crossing = holes
            .filter { middle > it.top && middle < it.bottom }
            .map { it.left.coerceIn(0f, width) to it.right.coerceIn(0f, width) }
            .sortedBy { it.first }
        val areas = mutableListOf<Rect>()
        var x = 0f
        for ((left, right) in crossing) {
            if (left > x) areas += Rect(x, top, left, bottom)
            x = maxOf(x, right)
        }
        if (x < width) areas += Rect(x, top, width, bottom)
        areas
    }
}
