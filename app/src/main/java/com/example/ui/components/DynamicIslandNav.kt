package com.example.ui.components

import android.content.Context
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class PrimaryTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    HOME("Home", Icons.Filled.Home, Icons.Outlined.Home, "nav_home"),
    CAPTURE("Capture", Icons.Filled.Mic, Icons.Outlined.Mic, "nav_capture"),
    STUDIO("Studio", Icons.Filled.GraphicEq, Icons.Outlined.GraphicEq, "nav_studio"),
    HISTORY("History", Icons.Filled.History, Icons.Outlined.History, "nav_history")
}

enum class HistoryFilter(val label: String) {
    ALL("All"),
    KHMER("Khmer"),
    ENGLISH("English")
}

data class CaptureDockState(
    val isUploadMode: Boolean = false,
    val languageLabel: String = "Auto",
    val isRecording: Boolean = false,
    val onCycleMode: () -> Unit = {},
    val onCycleLanguage: () -> Unit = {},
    val onPrimaryAction: () -> Unit = {}
)

data class StudioDockState(
    val hasActiveSession: Boolean = false,
    val isPlaying: Boolean = false,
    val speed: Float = 1.0f,
    val onTogglePlayPause: () -> Unit = {},
    val onSkipBack: () -> Unit = {},
    val onSkipForward: () -> Unit = {},
    val onCycleSpeed: () -> Unit = {}
)

data class HistoryDockState(
    val activeFilter: HistoryFilter = HistoryFilter.ALL,
    val onSelectFilter: (HistoryFilter) -> Unit = {}
)

private val IslandDarkSurface = Color(0xFF1A2342)
private val IslandLightSurface = Color(0xFF0B1020)
private val ScribeVioletAccent = Color(0xFF8B5CF6)
private val MutedIconSlate = Color(0xFF94A3B8)
private val FrostedPillFill = Color.White.copy(alpha = 0.11f)
private val HairlineWhiteBorder = Color.White.copy(alpha = 0.08f)

fun isSystemReducedMotion(context: Context): Boolean {
    return runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        ) == 0f
    }.getOrDefault(false)
}

@Composable
fun rememberDynamicIslandScrollConnection(
    enabled: Boolean,
    onScrollDelta: (Float) -> Unit
): NestedScrollConnection {
    return remember(enabled) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (enabled && available.y != 0f) {
                    onScrollDelta(available.y)
                }
                return Offset.Zero
            }
        }
    }
}

@Composable
fun DynamicIslandHost(
    currentTab: PrimaryTab,
    isDark: Boolean,
    isIslandVisible: Boolean,
    isToolRowVisible: Boolean,
    captureDock: CaptureDockState,
    studioDock: StudioDockState,
    historyDock: HistoryDockState,
    onSelectTab: (PrimaryTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current
    val reducedMotion = remember { isSystemReducedMotion(context) }

    val widthAnimMs = if (reducedMotion) 0 else 130
    val toolExpandMs = if (reducedMotion) 0 else 130
    val toolFadeInMs = if (reducedMotion) 0 else 110
    val toolShrinkMs = if (reducedMotion) 0 else 120
    val toolFadeOutMs = if (reducedMotion) 0 else 80
    val barShowMs = if (reducedMotion) 0 else 200
    val barHideMs = if (reducedMotion) 0 else 160

    val targetMaxWidth = if (currentTab == PrimaryTab.HOME) 268.dp else 346.dp
    val animatedMaxWidth by animateDpAsState(
        targetValue = targetMaxWidth,
        animationSpec = tween(durationMillis = widthAnimMs, easing = EaseOut),
        label = "islandWidth"
    )

    val islandSurface = if (isDark) IslandDarkSurface else IslandLightSurface
    val showDockedTools = currentTab != PrimaryTab.HOME && isToolRowVisible

    val performTick: () -> Unit = {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 12.dp, end = 12.dp, bottom = 16.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        AnimatedVisibility(
            visible = isIslandVisible,
            enter = slideInVertically(
                animationSpec = tween(durationMillis = barShowMs, easing = EaseOut),
                initialOffsetY = { it }
            ) + fadeIn(animationSpec = tween(durationMillis = barShowMs)),
            exit = slideOutVertically(
                animationSpec = tween(durationMillis = barHideMs, easing = EaseOut),
                targetOffsetY = { it }
            ) + fadeOut(animationSpec = tween(durationMillis = barHideMs))
        ) {
            Surface(
                modifier = Modifier
                    .widthIn(max = animatedMaxWidth)
                    .fillMaxWidth()
                    .animateContentSize(
                        animationSpec = if (reducedMotion) {
                            snap()
                        } else {
                            spring(
                                dampingRatio = 0.86f,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        }
                    ),
                shape = RoundedCornerShape(36.dp),
                color = islandSurface,
                border = BorderStroke(1.dp, HairlineWhiteBorder),
                shadowElevation = 8.dp
            ) {
                Column(
                    modifier = Modifier.padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Contextual Docked Tool Row above the primary 4-tab row
                    AnimatedVisibility(
                        visible = showDockedTools,
                        enter = expandVertically(
                            animationSpec = tween(durationMillis = toolExpandMs, easing = EaseOut)
                        ) + fadeIn(animationSpec = tween(durationMillis = toolFadeInMs)),
                        exit = shrinkVertically(
                            animationSpec = tween(durationMillis = toolShrinkMs, easing = EaseOut)
                        ) + fadeOut(animationSpec = tween(durationMillis = toolFadeOutMs))
                    ) {
                        AnimatedContent(
                            targetState = currentTab,
                            transitionSpec = {
                                (fadeIn(tween(toolFadeInMs, easing = FastOutSlowInEasing)) togetherWith
                                    fadeOut(tween(toolFadeOutMs)))
                                    .using(SizeTransform(clip = false))
                            },
                            label = "dockToolRow"
                        ) { tab ->
                            when (tab) {
                                PrimaryTab.CAPTURE -> CaptureToolRow(
                                    state = captureDock,
                                    onTick = performTick
                                )
                                PrimaryTab.STUDIO -> StudioToolRow(
                                    state = studioDock,
                                    onTick = performTick
                                )
                                PrimaryTab.HISTORY -> HistoryToolRow(
                                    state = historyDock,
                                    onTick = performTick
                                )
                                PrimaryTab.HOME -> Spacer(modifier = Modifier.height(0.dp))
                            }
                        }
                    }

                    // Primary 4-Tab Pill Bar: Home, Capture, Studio, History
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PrimaryTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            val pillBg by animateColorAsState(
                                targetValue = if (selected) ScribeVioletAccent else Color.Transparent,
                                animationSpec = tween(durationMillis = widthAnimMs, easing = FastOutSlowInEasing),
                                label = "tabPillColor"
                            )
                            val iconTint by animateColorAsState(
                                targetValue = if (selected) Color.White else MutedIconSlate,
                                animationSpec = tween(durationMillis = widthAnimMs, easing = FastOutSlowInEasing),
                                label = "tabIconTint"
                            )
                            val pillHorizontalPadding by animateDpAsState(
                                targetValue = if (selected) 15.dp else 12.dp,
                                animationSpec = tween(durationMillis = widthAnimMs, easing = EaseOut),
                                label = "tabPillPadding"
                            )
                            val interactionSource = remember { MutableInteractionSource() }

                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .height(48.dp)
                                    .then(
                                        if (selected) Modifier else Modifier.widthIn(min = 48.dp)
                                    )
                                    .clip(RoundedCornerShape(28.dp))
                                    .background(pillBg)
                                    .clickable(
                                        interactionSource = interactionSource,
                                        indication = null,
                                        onClick = {
                                            performTick()
                                            onSelectTab(tab)
                                        }
                                    )
                                    .padding(horizontal = pillHorizontalPadding)
                                    .testTag(tab.testTag),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label,
                                        tint = iconTint,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    AnimatedVisibility(
                                        visible = selected,
                                        enter = expandHorizontally(
                                            animationSpec = tween(durationMillis = widthAnimMs, easing = EaseOut)
                                        ) + fadeIn(animationSpec = tween(durationMillis = widthAnimMs)),
                                        exit = shrinkHorizontally(
                                            animationSpec = tween(durationMillis = toolFadeOutMs, easing = EaseOut)
                                        ) + fadeOut(animationSpec = tween(durationMillis = toolFadeOutMs))
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = tab.label,
                                                color = Color.White,
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CaptureToolRow(
    state: CaptureDockState,
    onTick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Frosted Pill 1: Mode cycler (Mic / Import)
        FrostedActionPill(
            icon = if (state.isUploadMode) Icons.Filled.UploadFile else Icons.Filled.Mic,
            label = if (state.isUploadMode) "Import" else "Mic",
            onClick = {
                onTick()
                state.onCycleMode()
            },
            modifier = Modifier
                .weight(1f)
                .testTag("dock_capture_mode_pill")
        )

        // Frosted Pill 2: Language cycler
        FrostedActionPill(
            icon = Icons.Filled.Translate,
            label = state.languageLabel,
            onClick = {
                onTick()
                state.onCycleLanguage()
            },
            modifier = Modifier
                .weight(1f)
                .testTag("dock_capture_lang_pill")
        )

        // Primary Accented Action Button (Record / Stop / Pick File)
        val ctaBg = if (state.isRecording) Color(0xFFF43F5E) else ScribeVioletAccent
        val ctaLabel = when {
            state.isRecording -> "Stop"
            state.isUploadMode -> "Pick"
            else -> "Rec"
        }
        val ctaIcon = when {
            state.isRecording -> Icons.Filled.Stop
            state.isUploadMode -> Icons.Filled.UploadFile
            else -> Icons.Filled.Mic
        }
        val interactionSource = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .height(44.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(ctaBg)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = {
                        onTick()
                        state.onPrimaryAction()
                    }
                )
                .padding(horizontal = 14.dp)
                .testTag("dock_capture_primary_button"),
            contentAlignment = Alignment.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = ctaIcon,
                    contentDescription = ctaLabel,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = ctaLabel,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun StudioToolRow(
    state: StudioDockState,
    onTick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        StudioCircleTool(
            onClick = {
                onTick()
                state.onSkipBack()
            },
            enabled = state.hasActiveSession,
            testTag = "dock_studio_back10"
        ) {
            Icon(
                imageVector = Icons.Filled.Replay10,
                contentDescription = "Skip back 10s",
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }

        StudioCircleTool(
            onClick = {
                onTick()
                state.onTogglePlayPause()
            },
            enabled = state.hasActiveSession,
            highlighted = state.isPlaying,
            testTag = "dock_studio_play_pause"
        ) {
            Icon(
                imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (state.isPlaying) "Pause" else "Play",
                tint = Color.White,
                modifier = Modifier.size(22.dp)
            )
        }

        StudioCircleTool(
            onClick = {
                onTick()
                state.onSkipForward()
            },
            enabled = state.hasActiveSession,
            testTag = "dock_studio_forward10"
        ) {
            Icon(
                imageVector = Icons.Filled.Forward10,
                contentDescription = "Skip forward 10s",
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }

        StudioCircleTool(
            onClick = {
                onTick()
                state.onCycleSpeed()
            },
            enabled = state.hasActiveSession,
            testTag = "dock_studio_speed"
        ) {
            Text(
                text = "${state.speed}x",
                color = Color.White,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun StudioCircleTool(
    onClick: () -> Unit,
    enabled: Boolean,
    testTag: String,
    highlighted: Boolean = false,
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val bg = when {
        !enabled -> FrostedPillFill.copy(alpha = 0.05f)
        highlighted -> ScribeVioletAccent
        else -> FrostedPillFill
    }
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(44.dp)
            .clip(CircleShape)
            .background(bg)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun HistoryToolRow(
    state: HistoryDockState,
    onTick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HistoryFilter.entries.forEach { filter ->
            val selected = state.activeFilter == filter
            val interactionSource = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .height(44.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(if (selected) Color.White else FrostedPillFill)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = {
                            onTick()
                            state.onSelectFilter(filter)
                        }
                    )
                    .testTag("dock_history_filter_${filter.name.lowercase()}"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = filter.label,
                    color = if (selected) Color(0xFF0F172A) else Color.White.copy(alpha = 0.85f),
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun FrostedActionPill(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(44.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(FrostedPillFill)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = Color.White,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                color = Color.White,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
fun DynamicIslandSideRail(
    currentTab: PrimaryTab,
    isDark: Boolean,
    onSelectTab: (PrimaryTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current
    val islandSurface = if (isDark) IslandDarkSurface else IslandLightSurface

    Surface(
        modifier = modifier
            .fillMaxHeight()
            .padding(start = 12.dp, top = 12.dp, bottom = 12.dp),
        shape = RoundedCornerShape(32.dp),
        color = islandSurface,
        border = BorderStroke(1.dp, HairlineWhiteBorder),
        shadowElevation = 8.dp
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            PrimaryTab.entries.forEach { tab ->
                val selected = currentTab == tab
                val interactionSource = remember { MutableInteractionSource() }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .size(width = 64.dp, height = 56.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(if (selected) ScribeVioletAccent else Color.Transparent)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                onSelectTab(tab)
                            }
                        )
                        .testTag(tab.testTag)
                ) {
                    Icon(
                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                        contentDescription = tab.label,
                        tint = if (selected) Color.White else MutedIconSlate,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = tab.label,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) Color.White else MutedIconSlate,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
