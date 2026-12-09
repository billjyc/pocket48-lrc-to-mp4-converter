package com.pockt48.lrc_to_cc_video.ui.components

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R

internal enum class WorkspaceDestination(@param:StringRes val label: Int, @param:DrawableRes val icon: Int) {
    Home(R.string.studio_workspace, R.drawable.ic_workspace_home),
    History(R.string.workspace_nav_history, R.drawable.ic_workspace_history),
    Settings(R.string.workspace_nav_settings, R.drawable.ic_workspace_settings),
}

@Composable
internal fun WorkspaceNavigation(
    active: WorkspaceDestination,
    onSelect: (WorkspaceDestination) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (bottomNavigation: @Composable () -> Unit) -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        if (maxWidth >= 600.dp) {
            Row {
                NavigationRail(Modifier.fillMaxHeight()) {
                    for (destination in WorkspaceDestination.entries) {
                        NavigationRailItem(
                            colors = NavigationRailItemDefaults.colors(selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary, indicatorColor = Color.Transparent),
                            selected = active == destination,
                            onClick = { onSelect(destination) },
                            icon = { Icon(painterResource(destination.icon), null) },
                            label = { Text(stringResource(destination.label)) },
                        )
                    }
                }
                Box(Modifier.weight(1f)) { content({}) }
            }
        } else {
            content {
                NavigationBar {
                    for (destination in WorkspaceDestination.entries) {
                        NavigationBarItem(
                            colors = NavigationBarItemDefaults.colors(selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary, indicatorColor = Color.Transparent),
                            selected = active == destination,
                            onClick = { onSelect(destination) },
                            icon = { Icon(painterResource(destination.icon), null) },
                            label = { Text(stringResource(destination.label)) },
                        )
                    }
                }
            }
        }
    }
}
