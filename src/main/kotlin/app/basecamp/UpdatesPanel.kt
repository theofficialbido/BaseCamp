package app.basecamp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.awt.Desktop
import java.net.URI

/** Settings, Updates: the version, the daily auto-check switch, "Check now", the status and the release notes. */
@Composable
fun UpdatesPanel(app: AppState) {
    val u = app.githubUpdate
    val r = u.release
    Panel(Modifier.fillMaxWidth()) {
        SectionTitle("Updates")
        Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("BaseCamp " + u.currentVersion, fontSize = 17.sp)
            Subtle("  (updates come from github.com/" + BuildInfo.updateRepo + ")", size = 12)
        }
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = app.settings.autoUpdateCheck, onCheckedChange = app::setAutoUpdateCheck)
            Text("Check for updates automatically (at most once a day)", Modifier.padding(start = 10.dp), fontSize = 14.sp)
        }
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { u.checkAsync(manual = true) }, enabled = !u.checking && u.working == null) { Text("Check now") }
            if (u.available) {
                Button(onClick = { app.installGithubUpdate() }, enabled = u.canInstall == null && u.working == null) { Text("Update and restart") }
            }
            if (u.checking) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Text(
                u.working ?: u.status,
                color = if (u.failed) Bad else MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp,
            )
        }
        u.progress?.let { LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) }
        if (app.settings.lastUpdateCheck > 0) Subtle("Last checked " + ago(app.settings.lastUpdateCheck, app.nowMillis), Modifier.padding(top = 6.dp), 12)
        if (u.available) u.canInstall?.let { Subtle(it, Modifier.padding(top = 6.dp), 12) }
        if (r != null && u.available) {
            Text("What's new in " + r.version, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
            Subtle(r.notes.ifBlank { "No release notes." }, Modifier.padding(top = 4.dp))
            if (r.pageUrl.startsWith("https://github.com/")) {
                TextButton(onClick = { runCatching { Desktop.getDesktop().browse(URI(r.pageUrl)) } }) { Text("Open release page") }
            }
        }
        Subtle(
            "Checking contacts api.github.com and sends no personal data. Updating downloads the release zip from GitHub, " +
                "replaces this app's files and restarts it; your data is kept.",
            Modifier.padding(top = 10.dp), 12,
        )
    }
}

/** The banner above every page when a newer release is out, or installing one failed. */
@Composable
fun UpdateBanner(app: AppState) {
    val u = app.githubUpdate
    val r = u.release
    val error = u.installError.takeIf { u.working == null }
    if (!u.available && u.working == null && error == null) return
    androidx.compose.foundation.layout.Box(Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp)) {
    Banner(
        title = if (error != null) "BaseCamp was not updated" else "BaseCamp " + r?.version.orEmpty() + " is available",
        body = u.working ?: error ?: (u.canInstall ?: "You have " + u.currentVersion + ". Your data is kept."),
        tone = if (error != null) Bad else Good,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (error != null) TextButton(onClick = { u.dismissInstallError() }) { Text("Dismiss") }
            if (u.available && u.canInstall == null && u.working == null) {
                Button(onClick = { app.installGithubUpdate() }) { Text(if (error != null) "Try again" else "Update and restart") }
            }
        }
    }
    }
}
