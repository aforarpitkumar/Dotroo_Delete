package com.dotroo.delete.ui

import android.app.Application
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.dotroo.delete.DotrooApp
import com.dotroo.delete.data.MediaAccess
import com.dotroo.delete.domain.Queues
import com.dotroo.delete.ui.screens.DeckScreen
import com.dotroo.delete.ui.screens.HomeScreen
import com.dotroo.delete.ui.screens.PermissionScreen
import com.dotroo.delete.ui.screens.ProgressScreen
import com.dotroo.delete.ui.screens.ResultScreen
import com.dotroo.delete.ui.screens.ReviewScreen
import com.dotroo.delete.ui.screens.SettingsScreen
import com.dotroo.delete.ui.screens.TrashScreen
import com.dotroo.delete.ui.screens.WelcomeScreen
import com.dotroo.delete.ui.theme.Dotroo
import com.dotroo.delete.ui.components.FloatingNavBar
import com.dotroo.delete.ui.components.NavItem
import android.net.Uri
import androidx.compose.ui.unit.dp

private object Routes {
    const val WELCOME = "welcome"
    const val PERMISSION = "permission"
    const val HOME = "home"
    const val TRASH = "trash"
    const val ACTIVITY = "activity"
    const val DECK = "deck/{id}"
    const val REVIEW = "review"
    const val RESULT = "result"
    const val SETTINGS = "settings"
    fun deck(id: String) = "deck/${Uri.encode(id)}"
}

@Composable
fun AppRoot(vm: MainViewModel, openQueue: String?, onQueueOpened: () -> Unit) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val s = settings ?: return
    val access by vm.access.collectAsStateWithLifecycle()
    val nav = rememberNavController()
    val ctx = LocalContext.current
    val colors = Dotroo.colors

    val start = remember {
        when {
            !s.onboardingDone -> Routes.WELCOME
            access == MediaAccess.DENIED -> Routes.PERMISSION
            else -> Routes.HOME
        }
    }

    // System confirmation dialog for trash / delete requests.
    val sender = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        vm.onSenderResult(r.resultCode == android.app.Activity.RESULT_OK)
    }
    LaunchedEffect(Unit) {
        vm.eventFlow.collect { e ->
            when (e) {
                is VmEvent.Launch -> sender.launch(IntentSenderRequest.Builder(e.sender).build())
                is VmEvent.Done -> nav.navigate(Routes.RESULT) { launchSingleTop = true }
            }
        }
    }
    LaunchedEffect(openQueue, access) {
        if (openQueue != null && access != MediaAccess.DENIED && s.onboardingDone) {
            nav.navigate(Routes.deck(openQueue))
            onQueueOpened()
        }
    }

    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val showBar = route == Routes.HOME || route == Routes.TRASH || route == Routes.ACTIVITY || route == Routes.SETTINGS

    Box(Modifier.fillMaxSize().background(colors.bg)) {
        NavHost(
            navController = nav,
            startDestination = start,
            modifier = Modifier.fillMaxSize(),
            enterTransition = { slideInHorizontally(tween(300)) { it / 6 } + fadeIn(tween(250)) },
            exitTransition = { fadeOut(tween(150)) },
            popEnterTransition = { fadeIn(tween(250)) },
            popExitTransition = { slideOutHorizontally(tween(250)) { it / 6 } + fadeOut(tween(200)) },
        ) {
            composable(Routes.WELCOME) {
                WelcomeScreen(onDone = { advanced ->
                    vm.completeSetup(advanced)
                    nav.navigate(if (vm.access.value == MediaAccess.DENIED) Routes.PERMISSION else Routes.HOME) { popUpTo(Routes.WELCOME) { inclusive = true } }
                })
            }
            composable(Routes.PERMISSION) {
                // Also covers access granted from Android's settings page, where no result comes back to the button.
                LaunchedEffect(access) {
                    if (access != MediaAccess.DENIED) nav.navigate(Routes.HOME) { popUpTo(Routes.PERMISSION) { inclusive = true } }
                }
                PermissionScreen(access, vm.requiredPermissions(), onResult = vm::onPermissionResult)
            }
            composable(Routes.HOME) {
                if (access == MediaAccess.DENIED) {
                    LaunchedEffect(Unit) { nav.navigate(Routes.PERMISSION) { popUpTo(Routes.HOME) { inclusive = true } } }
                } else {
                    HomeScreen(
                        vm, advanced = s.advancedMode,
                        onStart = { nav.navigate(Routes.deck(it)) },
                        onReview = { nav.navigate(Routes.REVIEW) },
                        onOpenTrash = { switchTab(nav, Routes.TRASH) },
                    )
                }
            }
            composable(Routes.TRASH) { TrashScreen(vm) }
            composable(Routes.ACTIVITY) { ProgressScreen(vm) }
            composable(
                Routes.DECK,
                arguments = listOf(navArgument("id") { type = NavType.StringType }),
                enterTransition = { slideInVertically(tween(320)) { it / 8 } + fadeIn(tween(250)) },
                popExitTransition = { slideOutVertically(tween(260)) { it / 8 } + fadeOut(tween(200)) },
            ) { entry ->
                val id = entry.arguments?.getString("id") ?: Queues.ALL
                val deckVm: DeckViewModel = viewModel(
                    key = "deck-$id",
                    factory = viewModelFactory { initializer { DeckViewModel((ctx.applicationContext as DotrooApp).container, id) } },
                )
                DeckScreen(
                    vm = deckVm, settings = s,
                    onExit = { nav.popBackStack() },
                    onReview = { nav.navigate(Routes.REVIEW) },
                    // Replaces this deck, so Back from the next one still returns to where the user started.
                    onNextQueue = { next -> nav.navigate(Routes.deck(next)) { popUpTo(Routes.DECK) { inclusive = true } } },
                    onFirstSwipe = { vm.markCoachSeen() },
                )
            }
            composable(Routes.REVIEW) { ReviewScreen(vm, s) { nav.popBackStack() } }
            composable(
                Routes.RESULT,
                enterTransition = { fadeIn(tween(300)) },
                popExitTransition = { fadeOut(tween(200)) },
            ) {
                ResultScreen(
                    vm, s,
                    onFreeNow = { vm.freeTrash(batchId = it) },
                    onNextQueue = { nav.navigate(Routes.HOME) { popUpTo(Routes.HOME) { inclusive = true } } },
                    onDone = { nav.navigate(Routes.HOME) { popUpTo(Routes.HOME) { inclusive = true } } },
                )
            }
            composable(Routes.SETTINGS) { SettingsScreen(vm, s) }
        }
        // Keeps scrolling content from running under the clock and status icons.
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .windowInsetsTopHeight(WindowInsets.statusBars)
                .background(Brush.verticalGradient(listOf(colors.bg, colors.bg.copy(alpha = 0.92f)))),
        )
        if (showBar) {
            Box(Modifier.align(Alignment.BottomCenter).padding(start = 16.dp, end = 16.dp, bottom = 10.dp).navigationBarsPadding()) {
                FloatingNavBar(
                    left = if (s.advancedMode) listOf(
                        NavItem(Routes.HOME, "Home", Icons.Outlined.Home),
                        NavItem(Routes.TRASH, "Trash", Icons.Outlined.Delete),
                    ) else listOf(NavItem(Routes.HOME, "Home", Icons.Outlined.Home)),
                    right = if (s.advancedMode) listOf(
                        NavItem(Routes.ACTIVITY, "Activity", Icons.Outlined.Insights),
                        NavItem(Routes.SETTINGS, "Settings", Icons.Outlined.Settings),
                    ) else listOf(NavItem(Routes.SETTINGS, "Settings", Icons.Outlined.Settings)),
                    selected = route,
                    onSelect = { switchTab(nav, it) },
                    onCenter = { vm.recommendedQueue { id -> nav.navigate(Routes.deck(id)) } },
                )
            }
        }
    }
}

private fun switchTab(nav: NavHostController, route: String) {
    nav.navigate(route) {
        popUpTo(Routes.HOME) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
