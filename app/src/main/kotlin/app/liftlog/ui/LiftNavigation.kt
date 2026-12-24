package app.liftlog.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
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

    Scaffold(
        bottomBar = {
            if (route == null || Tab.entries.any { it.route == route }) NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                Tab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = route == tab.route,
                        onClick = {
                            nav.navigate(tab.route) {
                                popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(tab.icon, contentDescription = null) },
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { padding ->
        NavHost(
            nav,
            startDestination = Tab.Calendar.route,
            modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
            enterTransition = { EnterTransition.None },
            exitTransition = { ExitTransition.None },
        ) {
            composable(Tab.Calendar.route) {
                CalendarScreen(
                    onOpenDay = { nav.navigate("day/${it.toEpochDay()}") },
                    onOpenWorkout = openWorkout,
                    onEditSchedule = editSchedule,
                )
            }
            composable(Tab.Progress.route) { ProgressScreen(onOpenExercise = { nav.navigate("exercise/$it") }) }
            composable(Tab.Settings.route) { SettingsScreen(onEditSchedule = editSchedule) }
            composable("schedule") { ScheduleScreen(onClose = { nav.popBackStack() }) }
            composable("workout") { WorkoutScreen(onClose = { nav.popBackStack() }) }
            composable("day/{date}", listOf(navArgument("date") { type = NavType.LongType })) {
                DayScreen(
                    date = LocalDate.ofEpochDay(it.arguments!!.getLong("date")),
                    onBack = { nav.popBackStack() },
                    onOpenWorkout = openWorkout,
                )
            }
            composable("exercise/{id}", listOf(navArgument("id") { type = NavType.LongType })) {
                ExerciseProgressScreen(exerciseId = it.arguments!!.getLong("id"), onBack = { nav.popBackStack() })
            }
        }
    }
}
