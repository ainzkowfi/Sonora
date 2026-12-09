package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.state.AppTab
import com.example.ui.theme.ThemeTokens
import com.styropyr0.prismal.PrismalBackdrop
import com.styropyr0.prismal.drawPrismalGlass
import com.styropyr0.prismal.effects.prismalBlur
import com.styropyr0.prismal.effects.prismalLens
import com.styropyr0.prismal.shapes.PrismalCapsule
import com.styropyr0.prismal.sources.PrismalGlassLayer
import com.styropyr0.prismal.sources.prismalGlassLayer
import com.styropyr0.prismal.sources.rememberPrismalGlassLayer
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private data class NavTabItem(
    val tab: AppTab,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
)

private val NAV_ITEMS = listOf(
    NavTabItem(
        tab = AppTab.HOME,
        labelRes = R.string.home_tab_label,
        selectedIcon = Icons.Filled.Home,
        unselectedIcon = Icons.Outlined.Home,
    ),
    NavTabItem(
        tab = AppTab.LIBRARY,
        labelRes = R.string.library_tab_label,
        selectedIcon = Icons.Filled.LibraryMusic,
        unselectedIcon = Icons.Outlined.LibraryMusic,
    ),
    NavTabItem(
        tab = AppTab.EQUALIZER,
        labelRes = R.string.equalizer_tab_label,
        selectedIcon = Icons.Filled.Equalizer,
        unselectedIcon = Icons.Outlined.Equalizer,
    ),
    NavTabItem(
        tab = AppTab.SETTINGS,
        labelRes = R.string.settings_tab_label,
        selectedIcon = Icons.Filled.Settings,
        unselectedIcon = Icons.Outlined.Settings,
    ),
)

@Composable
fun <T> LiquidGlassSegmentedPill(
    items: List<T>,
    selectedIndex: Int,
    onSelect: (Int, T) -> Unit,
    backdrop: PrismalBackdrop,
    modifier: Modifier = Modifier,
    pillHeight: Dp = ThemeTokens.NavBarHeight,
    containerTint: Color = Color(0x9A161618),
    dropletTint: Color = Color(0x1EFFFFFF),
    dropletHoldingTint: Color = Color(0x28FFFFFF),
    itemTestTag: (Int, T) -> String = { idx, _ -> "pill_tab_$idx" },
    itemContent: @Composable (item: T, index: Int, isActive: Boolean) -> Unit,
) {
    if (items.isEmpty()) return

    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val latestOnSelect by rememberUpdatedState(onSelect)
    val latestSelectedIndex by rememberUpdatedState(selectedIndex.coerceIn(0, items.lastIndex))

    val itemCount = items.size
    val maxIndex = (itemCount - 1).toFloat()

    val blobPosition = remember { Animatable(selectedIndex.coerceIn(0, items.lastIndex).toFloat()) }
    var isHolding by remember { mutableStateOf(false) }
    var hoveredIndex by remember { mutableIntStateOf(selectedIndex.coerceIn(0, items.lastIndex)) }

    LaunchedEffect(selectedIndex, itemCount) {
        val clamped = selectedIndex.coerceIn(0, items.lastIndex)
        if (!isHolding) {
            hoveredIndex = clamped
            blobPosition.animateTo(
                targetValue = clamped.toFloat(),
                animationSpec = spring(
                    dampingRatio = 0.74f,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
        }
    }

    val dropletScale by animateFloatAsState(
        targetValue = if (isHolding) 1.07f else 1.0f,
        animationSpec = spring(dampingRatio = 0.76f, stiffness = Spring.StiffnessMediumLow),
        label = "segmented_droplet_scale",
    )

    val capsuleShape = remember { PrismalCapsule() }
    val innerContentLayer = rememberPrismalGlassLayer()

    val outerBlurPx = with(density) { 24.dp.toPx() }
    val outerRefractionHeightPx = with(density) { 12.dp.toPx() }
    val outerRefractionAmountPx = with(density) { 26.dp.toPx() }

    val dropletBlurPx = with(density) { (if (isHolding) 4.dp else 10.dp).toPx() }
    val dropletRefractionHeightPx = with(density) { (if (isHolding) 16.dp else 10.dp).toPx() }
    val dropletRefractionAmountPx = with(density) { (if (isHolding) 34.dp else 20.dp).toPx() }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(pillHeight),
    ) {
        val totalWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val innerPad = 4.dp
        val innerPadPx = with(density) { innerPad.toPx() }
        val usableWidthPx = (totalWidthPx - innerPadPx * 2f).coerceAtLeast(1f)
        val tabWidthDp = (maxWidth - innerPad * 2) / itemCount
        val tabWidthPx = usableWidthPx / itemCount

        fun pointerXToContinuousIndex(xPx: Float): Float {
            val localX = (xPx - innerPadPx - tabWidthPx * 0.5f) / tabWidthPx
            return localX.coerceIn(0f, maxIndex)
        }

        fun pointerXToItemIndex(xPx: Float): Int {
            val relX = (xPx - innerPadPx).coerceIn(0f, usableWidthPx - 1f)
            return ((relX / usableWidthPx) * itemCount).toInt().coerceIn(0, itemCount - 1)
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawPrismalGlass(
                    backdrop = backdrop,
                    shape = { capsuleShape },
                    effects = {
                        prismalBlur(outerBlurPx)
                        prismalLens(
                            refractionHeight = outerRefractionHeightPx,
                            refractionAmount = outerRefractionAmountPx,
                            depthEffect = true,
                            chromaticAberration = 0.015f,
                        )
                    },
                    onDrawSurface = {
                        drawRect(containerTint)
                    },
                )
                .pointerInput(itemCount, totalWidthPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()

                        isHolding = true
                        val initialTarget = pointerXToContinuousIndex(down.position.x)
                        hoveredIndex = pointerXToItemIndex(down.position.x)

                        val glideJob = scope.launch {
                            blobPosition.animateTo(
                                targetValue = initialTarget,
                                animationSpec = spring(
                                    dampingRatio = 0.78f,
                                    stiffness = Spring.StiffnessMedium,
                                ),
                            )
                        }

                        var currentPointerX = down.position.x
                        var dragged = false

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            if (abs(change.position.x - down.position.x) > viewConfiguration.touchSlop * 0.5f) {
                                dragged = true
                            }
                            if (change.position.x != currentPointerX) {
                                currentPointerX = change.position.x
                                change.consume()
                                glideJob.cancel()

                                val continuous = pointerXToContinuousIndex(currentPointerX)
                                val newHover = continuous.roundToInt().coerceIn(0, itemCount - 1)
                                if (newHover != hoveredIndex) {
                                    hoveredIndex = newHover
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                scope.launch {
                                    blobPosition.snapTo(continuous)
                                }
                            }
                        }

                        glideJob.cancel()
                        isHolding = false

                        val releaseIdx = pointerXToItemIndex(currentPointerX)
                        hoveredIndex = releaseIdx
                        if (!dragged && releaseIdx != latestSelectedIndex) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        if (releaseIdx != latestSelectedIndex) {
                            latestOnSelect(releaseIdx, items[releaseIdx])
                        }
                        scope.launch {
                            blobPosition.animateTo(
                                targetValue = releaseIdx.toFloat(),
                                animationSpec = spring(
                                    dampingRatio = 0.74f,
                                    stiffness = Spring.StiffnessMediumLow,
                                ),
                            )
                        }
                    }
                },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPad)
                    .prismalGlassLayer(innerContentLayer),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEachIndexed { index, item ->
                    val isActive = if (isHolding) {
                        hoveredIndex == index
                    } else {
                        selectedIndex == index
                    }
                    val isSelectedTab = selectedIndex == index
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .semantics(mergeDescendants = true) {
                                role = Role.Tab
                                selected = isSelectedTab
                                onClick {
                                    if (!isSelectedTab) {
                                        latestOnSelect(index, item)
                                    }
                                    true
                                }
                            }
                            .testTag(itemTestTag(index, item)),
                        contentAlignment = Alignment.Center,
                    ) {
                        itemContent(item, index, isActive)
                    }
                }
            }

            Box(
                modifier = Modifier
                    .padding(innerPad)
                    .width(tabWidthDp)
                    .fillMaxHeight()
                    .graphicsLayer {
                        translationX = blobPosition.value * tabWidthPx
                        scaleX = dropletScale
                        scaleY = dropletScale
                    }
                    .drawPrismalGlass(
                        backdrop = innerContentLayer,
                        shape = { capsuleShape },
                        effects = {
                            prismalBlur(dropletBlurPx)
                            prismalLens(
                                refractionHeight = dropletRefractionHeightPx,
                                refractionAmount = dropletRefractionAmountPx,
                                depthEffect = true,
                                chromaticAberration = if (isHolding) 0.045f else 0.02f,
                            )
                        },
                        onDrawSurface = {
                            drawRect(if (isHolding) dropletHoldingTint else dropletTint)
                        },
                    ),
            )
        }
    }
}

@Composable
fun LiquidGlassNavBar(
    selectedTab: AppTab,
    glassLayer: PrismalGlassLayer,
    onSelectTab: (AppTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    LiquidGlassSegmentedPill(
        items = NAV_ITEMS,
        selectedIndex = selectedTab.index,
        onSelect = { _, item -> onSelectTab(item.tab) },
        backdrop = glassLayer,
        modifier = modifier
            .padding(horizontal = ThemeTokens.NavBarHorizontalMargin)
            .testTag("liquid_glass_navbar"),
        pillHeight = ThemeTokens.NavBarHeight,
        itemTestTag = { _, item -> "nav_tab_${item.tab.name.lowercase()}" },
    ) { item, _, isActive ->
        val label = stringResource(item.labelRes)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = if (isActive) item.selectedIcon else item.unselectedIcon,
                contentDescription = label,
                tint = if (isActive) ThemeTokens.CrimsonAccent else ThemeTokens.TextPrimary,
                modifier = Modifier.size(21.dp),
            )
            Text(
                text = label,
                color = if (isActive) ThemeTokens.CrimsonText else ThemeTokens.TextSecondary,
                fontSize = 10.sp,
                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}
