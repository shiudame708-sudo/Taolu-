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
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.taolu.app.ui.component.TaoluButton
import com.taolu.app.ui.component.TaoluDialog
import com.taolu.app.ui.screen.GuideScreen
import com.taolu.app.ui.screen.HomeScreen
import com.taolu.app.ui.screen.LibraryScreen
import com.taolu.app.ui.screen.QueueScreen
import com.taolu.app.ui.screen.SearchScreen
import com.taolu.app.ui.screen.SettingsScreen
import com.taolu.app.ui.theme.ColorPart
import com.taolu.app.ui.theme.Finish
import com.taolu.app.ui.theme.TaoluColors
import com.taolu.app.ui.theme.metallic
import com.taolu.app.ui.theme.metallicPill
import com.taolu.app.ui.theme.paintedBackground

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
    data object Guide : TaoluRoute("guide", Icons.AutoMirrored.Rounded.HelpOutline, R.string.taolu_guide)
}

private val bottomNavItems = listOf(
    TaoluRoute.Home,
    TaoluRoute.Search,
    TaoluRoute.Library,
    TaoluRoute.Settings,
)

private val QueueShape = RoundedCornerShape(14.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaoluNavGraph(asksForGuide: Boolean = false, onGuideAnswered: () -> Unit = {}) {
    val navController = rememberNavController()
    val downloadViewModel: SequentialDownloadViewModel = viewModel()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: TaoluRoute.Home.route
    val isQueueScreen = currentRoute == TaoluRoute.Queue.route

    fun openGuide() {
        navController.navigate(TaoluRoute.Guide.route) { launchSingleTop = true }
    }

    if (asksForGuide) {
        TaoluDialog(
            onDismissRequest = onGuideAnswered,
            title = { Text(stringResource(R.string.taolu_guide_question)) },
            text = { Text(stringResource(R.string.taolu_guide_question_text)) },
            confirmButton = {
                TaoluButton(
                    onClick = {
                        onGuideAnswered()
                        openGuide()
                    },
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Text(stringResource(R.string.taolu_guide_see))
                }
            },
            dismissButton = {
                OutlinedButton(onClick = onGuideAnswered, shape = MaterialTheme.shapes.medium) {
                    Text(stringResource(R.string.taolu_not_now))
                }
            },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(
                            if (isQueueScreen) R.string.action_queue else R.string.app_name,
                        ),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.metallic(ColorPart.APP_NAME),
                        color = TaoluColors.of(ColorPart.APP_NAME),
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
                        shape = QueueShape,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = Color.Transparent,
                        ),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .paintedBackground(ColorPart.QUEUE_BOX, QueueShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SwapVert,
                                contentDescription = stringResource(R.string.action_queue),
                                modifier = Modifier.metallic(ColorPart.QUEUE_ARROWS),
                                tint = TaoluColors.of(ColorPart.QUEUE_ARROWS),
                            )
                        }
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
                        val tabPart = if (selected) ColorPart.TAB_ACTIVE else ColorPart.TABS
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
                                Box(
                                    modifier = if (selected) Modifier.metallicPill() else Modifier,
                                ) {
                                    Icon(
                                        imageVector = item.icon,
                                        contentDescription = stringResource(item.labelRes),
                                        modifier = Modifier.metallic(tabPart),
                                    )
                                }
                            },
                            label = {
                                Text(
                                    text = stringResource(item.labelRes),
                                    modifier = Modifier.metallic(tabPart),
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = TaoluColors.of(ColorPart.TAB_ACTIVE),
                                selectedTextColor = TaoluColors.of(ColorPart.TAB_ACTIVE),
                                indicatorColor = if (TaoluColors.finishOf(ColorPart.TAB_PILL) == Finish.FLAT) {
                                    TaoluColors.of(ColorPart.TAB_PILL)
                                } else {
                                    Color.Transparent
                                },
                                unselectedIconColor = TaoluColors.of(ColorPart.TABS),
                                unselectedTextColor = TaoluColors.of(ColorPart.TABS),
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
            composable(TaoluRoute.Settings.route) {
                SettingsScreen(onOpenGuide = { openGuide() })
            }
            composable(TaoluRoute.Guide.route) {
                GuideScreen(onDone = { navController.popBackStack() })
            }
            composable(TaoluRoute.Queue.route) {
                QueueScreen(viewModel = downloadViewModel)
            }
        }
    }
}
