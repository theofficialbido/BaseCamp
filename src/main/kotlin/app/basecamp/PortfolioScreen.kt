package app.basecamp

import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PortfolioScreen(app: AppState) {
    var editing by remember { mutableStateOf<PortfolioItem?>(null) }
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<PortfolioItem?>(null) }
    val items = app.portfolio
    val published = items.count { it.status == PortfolioStatus.PUBLISHED }

    ScreenColumn {
        GradientHeader {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Portfolio", color = OnBanner, style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "$published of ${items.size} published. Proof of work while you have no degree yet.",
                        color = OnBannerMuted, style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Button(
                    onClick = { adding = true },
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = Color.White, contentColor = ThemePrimary,
                    ),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Text("Add item", modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (items.isEmpty()) {
                Panel(Modifier.fillMaxWidth()) {
                    SectionTitle("Nothing here yet")
                    Subtle(
                        "When your phone syncs a study plan, its write-ups and projects are added automatically. " +
                            "You can also add your own.",
                    )
                }
            }
            listOf(PortfolioStatus.PUBLISHED, PortfolioStatus.IN_PROGRESS, PortfolioStatus.IDEA).forEach { status ->
                val list = items.filter { it.status == status }
                if (list.isEmpty()) return@forEach
                SectionTitle("${status.label} (${list.size})")
                list.forEach { item -> ItemCard(item, onEdit = { editing = item }) }
            }
        }
    }

    if (adding) {
        ItemDialog(
            initial = PortfolioItem(app.newPortfolioId(), "", PortfolioKind.WRITE_UP, PortfolioStatus.IDEA, "", "", ""),
            title = "Add portfolio item",
            onDismiss = { adding = false },
            onSave = { if (app.savePortfolio(items + it)) adding = false },
            onDelete = null,
            error = app.saveError,
        )
    }
    editing?.let { item ->
        ItemDialog(
            initial = item,
            title = "Edit item",
            onDismiss = { editing = null },
            onSave = { updated -> if (app.savePortfolio(items.map { if (it.id == updated.id) updated else it })) editing = null },
            onDelete = { deleting = item },
            error = app.saveError,
        )
    }
    deleting?.let { item ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete this item?") },
            text = { Text("\"${item.title}\" is removed from your portfolio. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    if (app.savePortfolio(items.filter { it.id != item.id })) editing = null
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun ItemCard(item: PortfolioItem, onEdit: () -> Unit) {
    val uri = LocalUriHandler.current
    Panel(Modifier.fillMaxWidth().clickableCard(onEdit)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(item.title, fontWeight = FontWeight.SemiBold)
                Subtle(
                    listOf(item.kind.label, item.date.takeIf { it.isNotBlank() }, item.notes.takeIf { it.isNotBlank() })
                        .filterNotNull().joinToString("  ·  "),
                    size = 12,
                )
            }
            if (item.url.isNotBlank()) {
                IconButton(onClick = { runCatching { uri.openUri(if (item.url.startsWith("http")) item.url else "https://${item.url}") } }) {
                    Icon(Icons.Filled.OpenInNew, contentDescription = "Open link")
                }
            }
        }
    }
}

private fun Modifier.clickableCard(onClick: () -> Unit): Modifier =
    this.then(Modifier.clickable(onClick = onClick))

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ItemDialog(
    initial: PortfolioItem,
    title: String,
    onDismiss: () -> Unit,
    onSave: (PortfolioItem) -> Unit,
    onDelete: (() -> Unit)?,
    error: String?,
) {
    var name by remember { mutableStateOf(initial.title) }
    var kind by remember { mutableStateOf(initial.kind) }
    var status by remember { mutableStateOf(initial.status) }
    var url by remember { mutableStateOf(initial.url) }
    var notes by remember { mutableStateOf(initial.notes) }
    var date by remember { mutableStateOf(initial.date) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(name, { name = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Subtle("Type", size = 12)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PortfolioKind.values().forEach { k ->
                        FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(k.label) })
                    }
                }
                Subtle("Status", size = 12)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PortfolioStatus.values().forEach { s ->
                        FilterChip(
                            selected = status == s,
                            onClick = {
                                status = s
                                if (s == PortfolioStatus.PUBLISHED && date.isBlank()) date = LocalDate.now().toString()
                            },
                            label = { Text(s.label) },
                        )
                    }
                }
                OutlinedTextField(url, { url = it }, label = { Text("Link (GitHub, blog, certificate)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(date, { date = it }, label = { Text("Date (YYYY-MM-DD)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth())
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    onSave(initial.copy(title = name.trim(), kind = kind, status = status, url = url.trim(), date = date.trim(), notes = notes))
                },
            ) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, contentDescription = "Delete") }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}
