/*
 * Forked from Seal (GPL-3.0) by junkfood02.
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.taolu.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.junkfood.seal.R
import com.junkfood.seal.download.SequentialDownloadViewModel
import com.taolu.app.ui.screen.HomeScreen
import com.taolu.app.ui.screen.LibraryScreen
import com.taolu.app.ui.screen.SearchScreen
import com.taolu.app.ui.screen.SettingsScreen

sealed class TaoluRoute(
    val route: String,
    val icon: ImageVector,
    val labelRes: Int,
) {
    data object Home : TaoluRoute("home", Icons.Rounded.Home, R.string.nav_home)
    data object Search : TaoluRoute("search", Icons.Rounded.Search, R.string.nav_search)
    data object Library : TaoluRoute("library", Icons.Rounded.VideoLibrary, R.string.nav_library)
    data object Settings : TaoluRoute("settings", Icons.Rounded.Settings, R.string.nav_settings)
    data object Queue : TaoluRoute("queue", Icons.Rounded.SwapVert, R.string.action_queue)
}

private val bottomNavItems = listOf(
    TaoluRoute.Home,
    TaoluRoute.Search,
    TaoluRoute.Library,
    TaoluRoute.Settings,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaoluNavGraph() {
    val navController = rememberNavController()
    val downloadViewModel: SequentialDownloadViewModel = viewModel()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: TaoluRoute.Home.route
    val isQueueScreen = currentRoute == TaoluRoute.Queue.route

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(
                            if (isQueueScreen) R.string.action_queue else R.string.app_name,
                        ),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                },
                actions = {
                    FilledTonalIconButton(
                        onClick = {
                            if (!isQueueScreen) {
                                navController.navigate(TaoluRoute.Queue.route) {
                                    launchSingleTop = true
                                }
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SwapVert,
                            contentDescription = stringResource(R.string.action_queue),
                            tint = MaterialTheme.colorScheme.secondary,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        bottomBar = {
            if (!isQueueScreen) {
                NavigationBar(
                    modifier = Modifier.clip(
                        RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                    ),
                    containerColor = MaterialTheme.colorScheme.surface,
                ) {
                    bottomNavItems.forEach { item ->
                        val selected = currentRoute == item.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(item.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = stringResource(item.labelRes),
                                )
                            },
                            label = {
                                Text(text = stringResource(item.labelRes))
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.secondary,
                                selectedTextColor = MaterialTheme.colorScheme.secondary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = TaoluRoute.Home.route,
            modifier = Modifier.padding(innerPadding),
        ) {
            composable(TaoluRoute.Home.route) {
                HomeScreen(viewModel = downloadViewModel)
            }
            composable(TaoluRoute.Search.route) {
                SearchScreen(viewModel = downloadViewModel)
            }
            composable(TaoluRoute.Library.route) { LibraryScreen() }
            composable(TaoluRoute.Settings.route) { SettingsScreen() }
            composable(TaoluRoute.Queue.route) { PlaceholderScreen("Queue / Downloads") }
        }
    }
}

@Composable
private fun PlaceholderScreen(name: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.titleMedium,
        )
    }
}
