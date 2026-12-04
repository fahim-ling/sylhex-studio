package com.example.ui.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.SelfImprovement
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AccentBlue
import com.example.ui.theme.DeepNavyBackground
import com.example.ui.theme.SurfaceNavy
import com.example.ui.theme.TextMutedDark
import com.example.ui.theme.TextPrimaryDark
import com.example.ui.viewmodel.AppTab

private val navItems = listOf(
    Triple(AppTab.FOCUS, "Focus", Pair(Icons.Filled.Timer, Icons.Outlined.Timer)),
    Triple(AppTab.TASKS, "Tasks", Pair(Icons.Filled.CheckCircle, Icons.Outlined.CheckCircle)),
    Triple(AppTab.RHYTHM, "Rhythm", Pair(Icons.Filled.SelfImprovement, Icons.Outlined.SelfImprovement)),
    Triple(AppTab.LISTENING, "Listening", Pair(Icons.Filled.Headphones, Icons.Outlined.Headphones)),
    Triple(AppTab.INSIGHTS, "Insights", Pair(Icons.Filled.BarChart, Icons.Outlined.BarChart))
)

/**
 * Primary 5-tab bottom navigation bar used on Compact and Medium width screens.
 */
@Composable
fun BottomNavBar(
    selectedTab: AppTab,
    onTabSelected: (AppTab) -> Unit,
    modifier: Modifier = Modifier
) {
    NavigationBar(
        modifier = modifier.testTag("bottom_nav_bar"),
        containerColor = SurfaceNavy,
        contentColor = TextPrimaryDark
    ) {
        navItems.forEach { (tab, label, icons) ->
            val isSelected = selectedTab == tab
            NavigationBarItem(
                selected = isSelected,
                onClick = { onTabSelected(tab) },
                icon = {
                    Icon(
                        imageVector = if (isSelected) icons.first else icons.second,
                        contentDescription = label
                    )
                },
                label = {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium
                    )
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = DeepNavyBackground,
                    selectedTextColor = AccentBlue,
                    indicatorColor = AccentBlue,
                    unselectedIconColor = TextMutedDark,
                    unselectedTextColor = TextMutedDark
                ),
                modifier = Modifier.testTag("nav_tab_${label.lowercase()}")
            )
        }
    }
}

/**
 * Adaptive side NavigationRail for Expanded screens (tablets, ChromeOS, unfolded foldables)
 * preserving the exact 5 top-level destinations without cramped bottom icons.
 */
@Composable
fun SideNavRail(
    selectedTab: AppTab,
    onTabSelected: (AppTab) -> Unit,
    modifier: Modifier = Modifier
) {
    NavigationRail(
        modifier = modifier
            .statusBarsPadding()
            .testTag("side_nav_rail"),
        containerColor = SurfaceNavy,
        contentColor = TextPrimaryDark
    ) {
        Spacer(modifier = Modifier.height(12.dp))
        navItems.forEach { (tab, label, icons) ->
            val isSelected = selectedTab == tab
            NavigationRailItem(
                selected = isSelected,
                onClick = { onTabSelected(tab) },
                icon = {
                    Icon(
                        imageVector = if (isSelected) icons.first else icons.second,
                        contentDescription = label
                    )
                },
                label = {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall
                    )
                },
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = DeepNavyBackground,
                    selectedTextColor = AccentBlue,
                    indicatorColor = AccentBlue,
                    unselectedIconColor = TextMutedDark,
                    unselectedTextColor = TextMutedDark
                ),
                modifier = Modifier.testTag("nav_rail_${label.lowercase()}")
            )
        }
    }
}
