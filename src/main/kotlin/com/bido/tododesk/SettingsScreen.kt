package com.bido.tododesk

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import com.bido.tododesk.budget.HelperConfig
import java.awt.Desktop
import javax.swing.JFileChooser

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(app: AppState) {
    val clipboard = LocalClipboardManager.current
    val addresses = remember(app.serverRunning) { SyncServer.localAddresses() }
    var portText by remember(app.settings.port) { mutableStateOf(app.settings.port.toString()) }
    var copied by remember { mutableStateOf<String?>(null) }

    ScreenColumn {
        GradientHeader {
            Column {
                Text("Settings", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Text("Phone and BudgetSync connections, Claude memory and appearance.", color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp)
            }
        }
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Panel(Modifier.fillMaxWidth()) {
                SectionTitle("ToDo phone connection")
                Subtle(
                    "In the phone app open the Plan screen, Laptop sync, and enter the address, port and code below. " +
                        "Both devices must be on the same Wi-Fi.",
                )
                Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    Column {
                        Subtle("Address", size = 12)
                        if (addresses.isEmpty()) Text("No network address found", color = Warn)
                        addresses.forEach { Text(it, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace) }
                    }
                    Column {
                        Subtle("Port", size = 12)
                        Text(app.settings.port.toString(), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace)
                    }
                    Column {
                        Subtle("Pairing code", size = 12)
                        Text(app.settings.token, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace)
                    }
                }
                Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { clipboard.setText(AnnotatedString(app.settings.token)); copied = "Code copied" }) { Text("Copy code") }
                    OutlinedButton(onClick = { app.regenerateToken(); copied = "New code created. Enter it on the phone." }) { Text("New code") }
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
                        (app.lastSyncMillis?.let { " Last sync ${ago(it)}." } ?: " Waiting for the phone.")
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

            Panel(Modifier.fillMaxWidth()) {
                SectionTitle("BudgetSync connection")
                Subtle(
                    "The dashboard reads Budget numbers from the BudgetSync helper running on this PC. " +
                        "It finds the helper's port and pairing token automatically; override them only if that fails.",
                )
                val auto = remember { HelperConfig.detect() }
                val tokenShown = auto?.token?.let { if (it.length > 4) it.take(2) + "****" + it.takeLast(2) else "****" }
                Text(
                    if (auto == null) "Helper config not found at " + HelperConfig.configFile().path
                    else "Detected: port " + auto.port + ", token " + tokenShown,
                    fontFamily = FontFamily.Monospace, fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp),
                )
                var bPort by remember(app.settings.budgetPort) { mutableStateOf(app.settings.budgetPort?.toString().orEmpty()) }
                var bToken by remember(app.settings.budgetToken) { mutableStateOf(app.settings.budgetToken) }
                Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = bPort, onValueChange = { bPort = it.filter(Char::isDigit).take(5) },
                        label = { Text("Port override") }, singleLine = true, modifier = Modifier.padding(end = 4.dp),
                    )
                    OutlinedTextField(
                        value = bToken, onValueChange = { bToken = it },
                        label = { Text("Token override") }, singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    )
                }
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = {
                        app.setBudgetOverride(bPort.toIntOrNull()?.takeIf { it in 1024..65535 }, bToken)
                    }) { Text("Save and test") }
                    OutlinedButton(onClick = { app.refreshBudget() }) { Text("Test connection") }
                }
                Text(
                    budgetFetchMessage(app.budgetFetch),
                    color = if (app.budgetFetch is com.bido.tododesk.budget.BudgetFetch.Ok) Good else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp),
                )
            }

            Panel(Modifier.fillMaxWidth()) {
                SectionTitle("Claude memory folder")
                Subtle(
                    "A folder of plain Markdown, JSON and CSV files that is rewritten after every sync, review and " +
                        "portfolio change. Claude Code, Claude Desktop or any other tool can read it in future " +
                        "projects to know what you have learned, built and still need to practise. " +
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
                        copied = "Starter prompt copied. Paste it into Claude in any project."
                    }) { Text("Copy starter prompt for Claude") }
                }
                Subtle(
                    "Tip: add this folder to a Claude project or start Claude Code inside it. The CLAUDE.md file " +
                        "explains every file to Claude.",
                    modifier = Modifier.padding(top = 10.dp), size = 12,
                )
            }

            Panel(Modifier.fillMaxWidth()) {
                SectionTitle("Appearance")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeChoice.values().forEach { t ->
                        FilterChip(
                            selected = app.settings.theme == t,
                            onClick = { app.setTheme(t) },
                            label = { Text(t.name.lowercase().replaceFirstChar { it.uppercase() }) },
                        )
                    }
                }
            }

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
        dialogTitle = "Choose the Claude memory folder"
    }
    return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile.path else null
}
