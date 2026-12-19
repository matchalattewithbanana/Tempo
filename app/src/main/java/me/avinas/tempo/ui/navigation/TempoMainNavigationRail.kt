@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package me.avinas.tempo.ui.navigation

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.material3.WideNavigationRailValue
import androidx.compose.material3.rememberWideNavigationRailState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hierarchy
import me.avinas.tempo.R

/**
 * Expressive navigation rail: collapsed at Material medium widths and expanded at 840dp+.
 * No separate route state: selection is derived directly from NavController.
 */
@Composable
internal fun TempoMainNavigationRail(
    currentDestination: NavDestination?,
    onNavigateToHome: () -> Unit,
    onNavigateToStats: () -> Unit,
    onNavigateToHistory: () -> Unit,
    expanded: Boolean = false,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val railState = rememberWideNavigationRailState(
        initialValue = if (expanded) {
            WideNavigationRailValue.Expanded
        } else {
            WideNavigationRailValue.Collapsed
        }
    )
    LaunchedEffect(expanded, railState) {
        if (expanded) railState.expand() else railState.collapse()
    }

    data class Destination(
        val route: String,
        val selectedIcon: Int,
        val unselectedIcon: Int,
        val label: String,
        val onClick: () -> Unit
    )
    val showLabels = me.avinas.tempo.ui.theme.LocalTempoAppearance.current.showNavigationLabels
    val destinations = listOf(
        Destination(
            Screen.Home.route,
            R.drawable.material_symbol_home_filled,
            R.drawable.material_symbol_home,
            stringResource(R.string.nav_home),
            onNavigateToHome
        ),
        Destination(
            Screen.Stats.route,
            R.drawable.material_symbol_leaderboard_filled,
            R.drawable.material_symbol_leaderboard,
            stringResource(R.string.nav_stats),
            onNavigateToStats
        ),
        Destination(
            Screen.History.route,
            R.drawable.material_symbol_history,
            R.drawable.material_symbol_history,
            stringResource(R.string.nav_history),
            onNavigateToHistory
        )
    )
    WideNavigationRail(
        state = railState,
        modifier = modifier.fillMaxHeight()
    ) {
        destinations.forEachIndexed { index, destination ->
            val selected = currentDestination?.hierarchy?.any {
                it.route == destination.route
            } == true
            WideNavigationRailItem(
                modifier = Modifier.testTag("tempo_nav_$index"),
                railExpanded = railState.targetValue == WideNavigationRailValue.Expanded,
                selected = selected,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    destination.onClick()
                },
                icon = {
                    Icon(
                        painter = painterResource(
                            if (selected) destination.selectedIcon else destination.unselectedIcon
                        ),
                        contentDescription = if (showLabels) null else destination.label
                    )
                },
                label = {
                    if (showLabels) {
                        Text(
                            destination.label,
                            style = if (selected) {
                                MaterialTheme.typography.labelLargeEmphasized
                            } else {
                                MaterialTheme.typography.labelLarge
                            },
                            maxLines = 2
                        )
                    }
                }
            )
        }
    }
}
