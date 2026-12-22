package app.basecamp

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.swing.JFileChooser

private val WhenFmt = DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.ENGLISH)

private fun whenText(millis: Long): String = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(WhenFmt)

fun UpdateStatus.label(): String = when (this) {
    UpdateStatus.NEVER_REPORTED -> "Version unknown"
    UpdateStatus.UP_TO_DATE -> "Up to date"
    UpdateStatus.OUT_OF_DATE -> "Update available"
    UpdateStatus.SENT -> "Sent, waiting for the phone"
}

fun UpdateStatus.tone() = when (this) {
    UpdateStatus.UP_TO_DATE -> Good
    UpdateStatus.OUT_OF_DATE -> Warn
    UpdateStatus.SENT -> androidx.compose.ui.graphics.Color(0xFF4553C4)
    UpdateStatus.NEVER_REPORTED -> NeutralGrey
}

/** Settings section: this app and each phone app, what each runs, and the one button that updates it. */
@Composable
fun PhoneAppsPanel(app: AppState) {
    LaunchedEffect(Unit) {
        app.phoneUpdates.refreshAsync()
        app.desktopUpdate.refreshAsync()
    }
    Panel(Modifier.fillMaxWidth()) {
        SectionTitle("App updates")
        Subtle(
            "Each button builds the app from its project folder if anything changed. \"Update BaseCamp\" then restarts this " +
                "app on the new version. \"Update phone\" makes the new version ready for the phone: ToDo installs it on its next " +
                "sync, Budget Tracker when it checks for updates with BaseCamp as its update source. Your data is kept either way.",
        )
        DesktopAppCard(app, app.desktopUpdate.info)
        PhoneApp.values().forEach { a ->
            PhoneAppCard(app, a, app.phoneUpdates.info.getValue(a))
        }
    }
}

@Composable
private fun DesktopAppCard(app: AppState, i: DesktopUpdateInfo) {
    var showLog by remember { mutableStateOf(false) }
    val running = DesktopBuild.build
    val status = i.status
    UpdateCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("BaseCamp (this PC)", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Box(Modifier.padding(start = 12.dp).size(9.dp).background(status.tone(), CircleShape))
            Text(
                if (running == null) "Development run" else status.label(),
                color = status.tone(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 6.dp),
            )
        }
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            Column {
                Subtle("Running", size = 12)
                Text(running?.label ?: "Started from Gradle", fontFamily = FontFamily.Monospace, fontSize = 14.sp)
                running?.let { Subtle("Built " + whenText(it.builtAt), size = 12) }
            }
            Column {
                Subtle("Installed in", size = 12)
                Text(DesktopBuild.exe?.parentFile?.path ?: "Not installed", fontSize = 14.sp)
            }
            DevVersionColumn(i.devVersion, i.sourceChangedAt)
        }
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = { app.updateDesktop() }, enabled = i.working == null) {
                Text(if (status == UpdateStatus.UP_TO_DATE) "Rebuild and restart" else "Update BaseCamp")
            }
            OutlinedButton(onClick = { chooseProject(app.settings.desktopProject)?.let(app::setDesktopProject) }) { Text("Project folder") }
            if (i.log.isNotEmpty()) TextButton(onClick = { showLog = !showLog }) { Text(if (showLog) "Hide build log" else "Show build log") }
        }
        Subtle(app.settings.desktopProject, Modifier.padding(top = 6.dp), 12)
        WorkingLine(i.working, i.log)
        i.message?.let {
            Text(it, color = if (i.failed) Bad else MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
        }
        if (showLog || (i.failed && i.log.isNotEmpty())) BuildLog(i.log)
    }
}

/**
 * The version the project's source is at now, built or not, and when it last changed. This is what an update would
 * bring; a build sitting on this PC from earlier can be older than that, so it is not shown.
 */
@Composable
private fun DevVersionColumn(devVersion: String?, sourceChangedAt: Long?) {
    Column {
        Subtle("Latest in development", size = 12)
        if (sourceChangedAt == null) {
            Text("Project not found", fontSize = 14.sp, color = Warn)
        } else {
            Text(devVersion ?: "Version not set", fontFamily = FontFamily.Monospace, fontSize = 14.sp)
            Subtle("Last changed " + whenText(sourceChangedAt), size = 12)
        }
    }
}

/** The tinted box each app's update controls sit in. */
@Composable
private fun UpdateCard(content: @Composable () -> Unit) {
    Column(
        Modifier.padding(top = 14.dp).fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
            .padding(16.dp),
    ) { content() }
}

@Composable
private fun WorkingLine(working: String?, log: List<String>) {
    working ?: return
    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
        Subtle(working + (log.lastOrNull()?.let { l -> ": " + l.take(90) } ?: ""), Modifier.padding(start = 10.dp))
    }
}

@Composable
private fun BuildLog(log: List<String>) {
    Box(
        Modifier.padding(top = 10.dp).fillMaxWidth().heightIn(max = 220.dp)
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp))
            .verticalScroll(rememberScrollState(Int.MAX_VALUE)).horizontalScroll(rememberScrollState())
            .padding(10.dp),
    ) {
        Text(log.takeLast(120).joinToString("\n"), fontFamily = FontFamily.Monospace, fontSize = 11.sp)
    }
}

@Composable
private fun PhoneAppCard(app: AppState, a: PhoneApp, i: PhoneAppInfo) {
    var showLog by remember { mutableStateOf(false) }
    val status = i.status
    UpdateCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(a.label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Box(Modifier.padding(start = 12.dp).size(9.dp).background(status.tone(), CircleShape))
            Text(
                if (status == UpdateStatus.SENT && a == PhoneApp.BUDGET) "Ready, waiting for the phone to check" else status.label(),
                color = status.tone(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 6.dp),
            )
        }
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            Column {
                Subtle("On the phone", size = 12)
                Text(i.phone?.build?.label ?: "Not reported yet", fontFamily = FontFamily.Monospace, fontSize = 14.sp)
                i.phone?.let { Subtle("Built " + whenText(it.build.builtAt) + ", seen " + ago(it.seenAt, app.nowMillis), size = 12) }
            }
            DevVersionColumn(i.devVersion, i.sourceChangedAt)
        }
        if (status == UpdateStatus.NEVER_REPORTED) {
            Subtle(
                "This phone app is older than the update feature. Install the next build by hand once " +
                    "(copy " + (if (a == PhoneApp.TODO) "ToDo.apk" else "BudgetTracker.apk") + " to the phone); updates come from here after that.",
                modifier = Modifier.padding(top = 8.dp), size = 12,
            )
        }
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = { app.phoneUpdates.updatePhone(a) }, enabled = i.working == null) {
                Text(if (status != UpdateStatus.SENT) "Update phone" else if (a == PhoneApp.BUDGET) "Rebuild" else "Rebuild and send again")
            }
            if (status == UpdateStatus.SENT) TextButton(onClick = { app.phoneUpdates.cancelOffer(a) }) { Text("Withdraw") }
            OutlinedButton(onClick = { chooseProject(app.settings.project(a))?.let { app.setProjectDir(a, it) } }) { Text("Project folder") }
            if (i.log.isNotEmpty()) TextButton(onClick = { showLog = !showLog }) { Text(if (showLog) "Hide build log" else "Show build log") }
        }
        Subtle(app.settings.project(a), Modifier.padding(top = 6.dp), 12)
        WorkingLine(i.working, i.log)
        i.message?.let {
            Text(it, color = if (i.failed) Bad else MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
        }
        if (showLog || (i.failed && i.log.isNotEmpty())) BuildLog(i.log)
    }
}

private fun chooseProject(current: String): String? {
    val chooser = JFileChooser(current).apply {
        fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        dialogTitle = "Choose the app's project folder (the one with gradlew.bat)"
    }
    return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile.path else null
}
