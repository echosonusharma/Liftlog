package app.liftlog.settings

import android.Manifest
import android.app.ActivityManager
import android.app.NotificationManager
import android.app.usage.UsageStatsManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings as SystemSettings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.liftlog.reminders.ReminderNotifications
import app.liftlog.reminders.timeFormatter
import app.liftlog.ui.CardGap
import app.liftlog.ui.CardHeader
import app.liftlog.ui.LiftCard
import app.liftlog.ui.ScreenHeader
import app.liftlog.ui.ScreenPadding
import app.liftlog.ui.theme.Hue
import java.time.LocalDate

@Composable
fun SettingsScreen(onEditSchedule: () -> Unit) {
    val context = LocalContext.current
    val model = viewModel<SettingsViewModel>()
    val settings by model.store.settings.collectAsStateWithLifecycle(remember { model.store.current() })
    val weekly by model.weekly.collectAsStateWithLifecycle(null)

    var notificationsAllowed by remember { mutableStateOf(notificationsAllowed(context)) }
    var restricted by remember { mutableStateOf(backgroundRestricted(context)) }
    // Both are changed in system settings, so look again on the way back.
    LifecycleResumeEffect(Unit) {
        notificationsAllowed = notificationsAllowed(context)
        restricted = backgroundRestricted(context)
        onPauseOrDispose {}
    }
    val allowNotifications = rememberAllowNotifications { notificationsAllowed = notificationsAllowed(context) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenHeader("Settings")
        Column(
            Modifier.padding(start = ScreenPadding, end = ScreenPadding, bottom = ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(CardGap),
        ) {
            LiftCard(onClick = onEditSchedule) {
                CardHeader(
                    Icons.Outlined.CalendarMonth, Hue.Sky, "Workout days",
                    // Blank, not absent, while loading, so the card doesn't change height.
                    weekly?.let { scheduleSummary(it, timeFormatter(context)) } ?: " ",
                ) {
                    Icon(
                        Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            RemindersCard(
                settings,
                onReminders = { on ->
                    model.store.setReminders(on)
                    if (on && !notificationsAllowed) allowNotifications()
                },
                onSnooze = model.store::setSnoozeMinutes,
            )
            if (settings.reminders && !notificationsAllowed) Notice(
                Icons.Outlined.NotificationsOff, "Notifications are off",
                "Reminders can't appear until you allow them.",
                "Allow notifications", allowNotifications,
            )
            if (settings.reminders && restricted) Notice(
                Icons.Outlined.BatteryAlert, "Battery use is restricted",
                "Your phone may hold reminders back. In the app's battery settings, allow background use.",
                "Open app settings",
            ) { context.startActivity(Intent(SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri(context))) }
            ExportCard(model)
            Text(
                "Liftlog ${remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName }}",
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RemindersCard(settings: Settings, onReminders: (Boolean) -> Unit, onSnooze: (Int) -> Unit) = LiftCard {
    CardHeader(Icons.Outlined.Notifications, Hue.Rose, "Reminders", "A notification at workout time") {
        Switch(settings.reminders, onReminders, Modifier.semantics { contentDescription = "Reminders" })
    }
    if (settings.reminders) {
        Spacer(Modifier.height(16.dp))
        Text("Snooze length", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            SNOOZE_CHOICES.forEachIndexed { i, minutes ->
                SegmentedButton(
                    selected = settings.snoozeMinutes == minutes,
                    onClick = { onSnooze(minutes) },
                    shape = SegmentedButtonDefaults.itemShape(i, SNOOZE_CHOICES.size),
                    modifier = Modifier.heightIn(min = 48.dp),
                    icon = {},
                ) { Text("$minutes min", maxLines = 1) }
            }
        }
    }
}

@Composable
private fun Notice(icon: ImageVector, title: String, text: String, action: String, onClick: () -> Unit) = LiftCard {
    CardHeader(icon, MaterialTheme.colorScheme.error, title, text)
    Spacer(Modifier.height(12.dp))
    OutlinedButton(onClick, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(action) }
}

@Composable
private fun ExportCard(model: SettingsViewModel) = LiftCard {
    CardHeader(Icons.Outlined.FileUpload, Hue.Mint, "Export", "JSON is a full backup. CSV lists your sets for a spreadsheet.")
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ExportFormat.entries.forEach { format ->
            val picker = rememberLauncherForActivityResult(CreateDocument(format.mime)) { uri ->
                if (uri != null) model.export(format, uri)
            }
            OutlinedButton(
                onClick = {
                    try {
                        picker.launch("liftlog-${LocalDate.now()}.${format.extension}")
                    } catch (e: ActivityNotFoundException) {
                        model.exportFailed(e)
                    }
                },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                enabled = !model.exporting,
            ) { Text("Export ${format.name}") }
        }
    }
    model.exportResult?.let {
        Spacer(Modifier.height(8.dp))
        Text(
            it.message,
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium,
            color = if (it.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** Shows the system prompt while Android still allows it, and system settings after a refusal. */
@Composable
private fun rememberAllowNotifications(onResult: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var askedAt by remember { mutableLongStateOf(0L) }
    val prompt = rememberLauncherForActivityResult(RequestPermission()) { granted ->
        onResult()
        // Android answers "no" without a prompt once blocked. Only the speed of the answer tells that
        // apart from a prompt the user closed, which should not throw them into system settings.
        if (!granted && SystemClock.elapsedRealtime() - askedAt < 400) openNotificationSettings(context)
    }
    return {
        val permission = Manifest.permission.POST_NOTIFICATIONS
        val granted = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
        if (granted || activity?.shouldShowRequestPermissionRationale(permission) == true) {
            openNotificationSettings(context)
        } else {
            askedAt = SystemClock.elapsedRealtime()
            prompt.launch(permission)
        }
    }
}

private fun openNotificationSettings(context: Context) = context.startActivity(
    Intent(SystemSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(SystemSettings.EXTRA_APP_PACKAGE, context.packageName),
)

private fun packageUri(context: Context) = Uri.fromParts("package", context.packageName, null)

private fun notificationsAllowed(context: Context): Boolean {
    val manager = context.getSystemService(NotificationManager::class.java)
    // The channel can be blocked on its own; before the first reminder it does not exist yet.
    val channel = manager.getNotificationChannel(ReminderNotifications.CHANNEL)
    return manager.areNotificationsEnabled() && channel?.importance != NotificationManager.IMPORTANCE_NONE
}

private fun backgroundRestricted(context: Context): Boolean =
    context.getSystemService(ActivityManager::class.java).isBackgroundRestricted ||
        context.getSystemService(UsageStatsManager::class.java).appStandbyBucket >= UsageStatsManager.STANDBY_BUCKET_RESTRICTED
