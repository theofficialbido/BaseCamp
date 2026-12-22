package app.basecamp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.awt.Desktop
import javax.swing.JFileChooser

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(app: AppState) {
    val clipboard = LocalClipboardManager.current
    val addresses = remember(app.serverRunning) { SyncServer.localAddresses() }
    var portText by remember(app.settings.port) { mutableStateOf(app.settings.port.toString()) }
    var copied by remember { mutableStateOf<String?>(null) }
    var promptCopied by remember { mutableStateOf(false) }
    var confirmNewCode by remember { mutableStateOf(false) }

    if (confirmNewCode) {
        AlertDialog(
            onDismissRequest = { confirmNewCode = false },
            title = { Text("Create a new pairing code?") },
            text = { Text("The current code stops working at once. Neither phone app syncs again until you enter the new code in it.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmNewCode = false
                    copied = if (app.regenerateToken()) "New code created. Enter it in both phone apps." else null
                }) { Text("Create new code") }
            },
            dismissButton = { TextButton(onClick = { confirmNewCode = false }) { Text("Cancel") } },
        )
    }

    ScreenColumn {
        BrandHeader("Settings", "Phone connection, phone app updates, budget sync, the notes folder for AI assistants and appearance.")
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Panel(Modifier.fillMaxWidth()) {
                SectionTitle("Phone connection (ToDo and Budget apps)")
                Subtle(
                    "Enter the same address, port and code in both phone apps: ToDo and Budget Tracker (Settings in each). " +
                        "Both devices must be on the same Wi-Fi.",
                )
                Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    Column {
                        Subtle("Address", size = 12)
                        if (addresses.isEmpty()) Text("No network address found", color = textTone(Warn))
                        addresses.forEach { Text(it, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace) }
                    }
                    Column {
                        Subtle("Port", size = 12)
                        Text(app.settings.port.toString(), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace)
                    }
                    Column {
                        Subtle("Pairing code", size = 12)
                        Text(AppSettings.display(app.settings.token), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace)
                    }
                }
                Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { clipboard.setText(AnnotatedString(AppSettings.display(app.settings.token))); copied = "Code copied" }) { Text("Copy code") }
                    OutlinedButton(onClick = { confirmNewCode = true }) { Text("New code") }
                    copied?.let { Subtle(it) }
                }
                Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = portText,
                        onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                        label = { Text("Port") },
                        singleLine = true,
                        modifier = Modifier.padding(end = 4.dp),
                    )
                    OutlinedButton(
                        onClick = { portText.toIntOrNull()?.takeIf { it in 1024..65535 }?.let(app::setPort) },
                        enabled = portText.toIntOrNull()?.let { it in 1024..65535 && it != app.settings.port } == true,
                    ) { Text("Change port") }
                }
                val status = when {
                    app.serverError != null -> app.serverError!!
                    app.serverRunning -> "Listening on port ${app.settings.port}." +
                        (app.lastSyncMillis?.let { " Last sync ${ago(it, app.nowMillis)}." } ?: " Waiting for the phone.")
                    else -> "Not running."
                }
                Text(
                    status,
                    color = if (app.serverError != null) Bad else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp),
                )
                Subtle(
                    "The first time, Windows may ask to allow this app on private networks. Choose private networks only.",
                    modifier = Modifier.padding(top = 4.dp), size = 12,
                )
            }

            UpdatesPanel(app)

            PhoneAppsPanel(app)

            Panel(Modifier.fillMaxWidth()) {
                SectionTitle("Budget phone sync")
                Subtle(
                    "The Budget pages show what the Budget phone app last sent to this PC. " +
                        "It syncs on every change and hourly while it is on the same Wi-Fi.",
                )
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { app.refreshBudget() }) { Text("Check now") }
                    Text(
                        app.budgetStatusText(),
                        color = if (app.budgetFresh() == Freshness.LIVE) textTone(Good) else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp, modifier = Modifier.padding(start = 12.dp),
                    )
                }
            }

            Panel(Modifier.fillMaxWidth()) {
                SectionTitle("Budget workbook (backups only)")
                Subtle(
                    "The old Budget.xlsx is no longer shown on the Budget pages. It is only kept for daily backups " +
                        "and for phones that still use the old sync.",
                )
                Text(
                    app.settings.workbookPath,
                    fontFamily = FontFamily.Monospace, fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp),
                )
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { chooseWorkbook(app.settings.workbookPath)?.let(app::setWorkbookPath) }) { Text("Choose file") }
                }
            }


            Panel(Modifier.fillMaxWidth()) {
                SectionTitle("Progress notes folder (optional)")
                Subtle(
                    "A folder of plain Markdown, JSON and CSV files that is rewritten after every sync, review and " +
                        "portfolio change. Claude Code, Claude Desktop or any other tool can read it in future " +
                        "projects to know what you have learned, built and still need to practice. " +
                        "Nothing is uploaded: you decide when Claude sees it.",
                )
                Text(
                    app.settings.memoryDir,
                    fontFamily = FontFamily.Monospace, fontSize = 13.sp,
                    modifier = Modifier.padding(top = 12.dp),
                )
                app.memoryMessage?.let { Subtle(it, Modifier.padding(top = 2.dp), 12) }
                FlowRow(
                    Modifier.padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(onClick = {
                        app.memoryFolder.mkdirs()
                        app.refreshMemory()
                        runCatching { Desktop.getDesktop().open(app.memoryFolder) }
                    }) { Text("Open folder") }
                    OutlinedButton(onClick = { chooseFolder(app.settings.memoryDir)?.let(app::setMemoryDir) }) { Text("Change folder") }
                    OutlinedButton(onClick = { app.refreshMemory() }) { Text("Rebuild files") }
                    OutlinedButton(onClick = {
                        clipboard.setText(AnnotatedString(MemoryWriter.starterPrompt(app.memoryFolder)))
                        promptCopied = true
                    }) { Text("Copy starter prompt for Claude") }
                }
                if (promptCopied) Subtle("Starter prompt copied. Paste it into Claude in any project.", Modifier.padding(top = 8.dp))
                Subtle(
                    "Tip: add this folder to a Claude project or start Claude Code inside it. The CLAUDE.md file " +
                        "explains every file to Claude.",
                    modifier = Modifier.padding(top = 10.dp), size = 12,
                )
            }

            AppearancePanel(app)

            Panel(Modifier.fillMaxWidth()) {
                SectionTitle("Where your data lives")
                Text(app.dir.root.path, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                Subtle(
                    "Snapshots, history, reviews and the portfolio are stored here. Deleting the folder resets the app; " +
                        "the next sync from the phone brings your tasks back.",
                    modifier = Modifier.padding(top = 6.dp), size = 12,
                )
            }
        }
    }
}

private fun chooseFolder(current: String): String? {
    val chooser = JFileChooser(current).apply {
        fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        dialogTitle = "Choose the progress notes folder"
    }
    return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile.path else null
}

private fun chooseWorkbook(current: String): String? {
    val chooser = JFileChooser(java.io.File(current).parentFile ?: java.io.File(".")).apply {
        fileSelectionMode = JFileChooser.FILES_ONLY
        dialogTitle = "Choose Budget.xlsx"
        fileFilter = javax.swing.filechooser.FileNameExtensionFilter("Excel workbook (*.xlsx)", "xlsx")
    }
    return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile.path else null
}
