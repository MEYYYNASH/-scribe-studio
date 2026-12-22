package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

data class IslandNavItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
    val hasBadge: Boolean = false
)

/**
 * Clean floating island capsule inspired by modern iOS/Material 3 pill docks:
 * - Crisp obsidian/frosted capsule hovering above the navigation bar
 * - Selected item highlights inside a bright circular/rounded pill with high-contrast icon
 * - Generous 48.dp+ touch targets and optional stacked quick-tray pill above
 */
@Composable
fun FloatingIslandNavBar(
    items: List<IslandNavItem>,
    currentRoute: String,
    onSelect: (String) -> Unit,
    isDark: Boolean = isSystemInDarkTheme(),
    modifier: Modifier = Modifier
) {
    val capsuleColor = if (isDark) Color(0xFF14141E).copy(alpha = 0.92f) else Color(0xFF13131A).copy(alpha = 0.94f)
    val borderBrush = Brush.verticalGradient(
        listOf(
            Color.White.copy(alpha = 0.20f),
            Color.White.copy(alpha = 0.06f)
        )
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 22.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 360.dp)
                .fillMaxWidth(),
            shape = CircleShape,
            color = Color.Transparent,
            border = BorderStroke(1.dp, borderBrush),
            shadowElevation = 22.dp
        ) {
            Row(
                modifier = Modifier
                    .background(capsuleColor)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.forEach { item ->
                    val selected = currentRoute == item.route
                    val pillBg by animateColorAsState(
                        targetValue = if (selected) Color.White else Color.Transparent,
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "islandPillBg"
                    )
                    val iconTint by animateColorAsState(
                        targetValue = if (selected) Color(0xFF111118) else Color.White.copy(alpha = 0.68f),
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "islandIconTint"
                    )
                    val pillWidth by animateDpAsState(
                        targetValue = if (selected) 56.dp else 50.dp,
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "islandPillWidth"
                    )

                    val interactionSource = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .size(width = pillWidth, height = 50.dp)
                            .clip(CircleShape)
                            .background(pillBg)
                            .clickable(
                                interactionSource = interactionSource,
                                indication = ripple(bounded = true),
                                onClick = { onSelect(item.route) }
                            )
                            .testTag(item.testTag),
                        contentAlignment = Alignment.Center
                    ) {
                        BadgedBox(
                            badge = {
                                if (item.hasBadge) {
                                    Badge(containerColor = MaterialTheme.colorScheme.secondary)
                                }
                            }
                        ) {
                            Icon(
                                imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                contentDescription = item.label,
                                tint = iconTint,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FloatingIslandNavRail(
    items: List<IslandNavItem>,
    currentRoute: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val railShape = RoundedCornerShape(32.dp)
    val borderBrush = Brush.verticalGradient(
        listOf(
            Color.White.copy(alpha = 0.20f),
            Color.White.copy(alpha = 0.06f)
        )
    )

    Surface(
        modifier = modifier
            .fillMaxHeight()
            .padding(start = 12.dp, top = 12.dp, bottom = 12.dp),
        shape = railShape,
        color = Color.Transparent,
        border = BorderStroke(1.dp, borderBrush),
        shadowElevation = 18.dp
    ) {
        Column(
            modifier = Modifier
                .background(Color(0xFF14141E).copy(alpha = 0.92f))
                .padding(horizontal = 10.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            items.forEach { item ->
                val selected = currentRoute == item.route
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .size(width = 60.dp, height = 56.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .then(if (selected) Modifier.background(Color.White) else Modifier)
                        .clickable { onSelect(item.route) }
                        .testTag(item.testTag),
                    verticalArrangement = Arrangement.Center
                ) {
                    BadgedBox(
                        badge = {
                            if (item.hasBadge) Badge(containerColor = MaterialTheme.colorScheme.secondary)
                        }
                    ) {
                        Icon(
                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                            contentDescription = item.label,
                            tint = if (selected) Color(0xFF111118) else Color.White.copy(alpha = 0.68f),
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        color = if (selected) Color(0xFF111118) else Color.White.copy(alpha = 0.68f),
                        maxLines = 1
                    )
                }
            }
        }
    }
}
