package app.liftlog.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.liftlog.calendar.CalendarScreen
import app.liftlog.day.DayScreen
import app.liftlog.progress.ExerciseProgressScreen
import app.liftlog.progress.ProgressScreen
import app.liftlog.schedule.ScheduleScreen
import app.liftlog.settings.SettingsScreen
import app.liftlog.workout.WorkoutScreen
import java.time.LocalDate

private enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    Calendar("calendar", "Calendar", Icons.Outlined.CalendarMonth),
    Progress("progress", "Progress", Icons.AutoMirrored.Outlined.ShowChart),
    Settings("settings", "Settings", Icons.Outlined.Settings),
}

@Composable
fun LiftNavigation(startWorkout: Boolean, onStartWorkoutHandled: () -> Unit) {
    val nav = rememberNavController()
    val route = nav.currentBackStackEntryAsState().value?.destination?.route
    val openWorkout = { nav.navigate("workout") { launchSingleTop = true } }
    val editSchedule = { nav.navigate("schedule") { launchSingleTop = true } }

    LaunchedEffect(startWorkout) {
        if (startWorkout) {
            openWorkout()
            onStartWorkoutHandled()
        }
    }

    val onTab = route == null || Tab.entries.any { it.route == route }

    Surface(Modifier.fillMaxSize()) {
        NavHost(
            nav,
            startDestination = Tab.Calendar.route,
            enterTransition = { if (targetState.isTab) Motion.screenIn else Motion.push },
            exitTransition = { Motion.screenOut },
            popEnterTransition = { Motion.screenIn },
            popExitTransition = { if (initialState.isTab) Motion.screenOut else Motion.pop },
        ) {
            composable(Tab.Calendar.route) {
                TabContent {
                    CalendarScreen(
                        onOpenDay = { nav.navigate("day/${it.toEpochDay()}") },
                        onOpenWorkout = openWorkout,
                        onEditSchedule = editSchedule,
                    )
                }
            }
            composable(Tab.Progress.route) { TabContent { ProgressScreen(onOpenExercise = { nav.navigate("exercise/$it") }) } }
            composable(Tab.Settings.route) { TabContent { SettingsScreen(onEditSchedule = editSchedule) } }
            composable("schedule") { PushedContent { ScheduleScreen(onClose = { nav.popBackStack() }) } }
            // Colours the area behind the system bars itself.
            composable("workout") { WorkoutScreen(onClose = { nav.popBackStack() }) }
            composable("day/{date}", listOf(navArgument("date") { type = NavType.LongType })) {
                PushedContent {
                    DayScreen(
                        date = LocalDate.ofEpochDay(it.arguments!!.getLong("date")),
                        onBack = { nav.popBackStack() },
                        onOpenWorkout = openWorkout,
                    )
                }
            }
            composable("exercise/{id}", listOf(navArgument("id") { type = NavType.LongType })) {
                PushedContent {
                    ExerciseProgressScreen(exerciseId = it.arguments!!.getLong("id"), onBack = { nav.popBackStack() })
                }
            }
        }
        // Over the content rather than beside it, so screens keep their size while it comes and goes.
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            AnimatedVisibility(
                onTab,
                enter = Motion.fadeIn + slideInVertically(Motion.arrive()) { it },
                exit = Motion.fadeOut + slideOutVertically(Motion.leave()) { it },
            ) {
                TabBar(route) { tab ->
                    nav.navigate(tab.route) {
                        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
            }
        }
    }
}

private val NavBackStackEntry.isTab get() = Tab.entries.any { it.route == destination.route }

/** Height of Material's navigation bar. */
private val TabBarHeight = 80.dp

@Composable
private fun TabBar(route: String?, onSelect: (Tab) -> Unit) =
    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Tab.entries.forEach { tab ->
            NavigationBarItem(
                selected = route == tab.route,
                onClick = { onSelect(tab) },
                icon = { Icon(tab.icon, contentDescription = null) },
                label = { Text(tab.label) },
            )
        }
    }

@Composable
private fun TabContent(content: @Composable () -> Unit) =
    Box(Modifier.fillMaxSize().systemBarsPadding().padding(bottom = TabBarHeight)) { content() }

@Composable
private fun PushedContent(content: @Composable () -> Unit) =
    // The bottom is left to the screen, whose content scrolls on beneath the gesture bar.
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) { content() }
