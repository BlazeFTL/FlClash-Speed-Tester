package app.ftl.speedtest

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AgentScreen(model: SpeedModel, back: () -> Unit) {
    var editing by rememberSaveable { mutableIntStateOf(-1) }
    var removing by remember { mutableIntStateOf(-1) }
    var held by remember { mutableIntStateOf(-1) }
    var at by remember { mutableStateOf(Offset.Zero) }
    BackHandler(onBack = back)
    Page("User agent", back, actions = { CircleButton(Ico.addCircle, "Add user agent") { editing = model.agents.size } }) {
        Header("Built-in")
        Tile {
            AGENTS.forEachIndexed { i, item ->
                if (i > 0) Line()
                AgentRow(item, model.agent == item.value, Modifier.clickable { model.useAgent(item.value) })
            }
        }
        if (model.agents.isNotEmpty()) {
            Header("Custom")
            Tile {
                model.agents.forEachIndexed { i, item ->
                    if (i > 0) Line()
                    Box {
                        AgentRow(item, model.agent == item.value, Modifier.pressAt { at = it }.combinedClickable(onLongClick = { held = i }) { model.useAgent(item.value) })
                        HeldMenu(held == i, at, { held = -1 }) {
                            Item("Edit", Ico.edit) { held = -1; editing = i }
                            Item("Delete", Ico.trash, danger = true) { held = -1; removing = i }
                        }
                    }
                }
            }
        }
    }
    if (editing >= 0) AgentDialog(model.agents.getOrNull(editing), { editing = -1 }) {
        model.saveAgent(editing, it)
        editing = -1
    }
    model.agents.getOrNull(removing)?.let { item ->
        val target = removing
        ConfirmDelete(item.name, { removing = -1 }) { model.deleteAgent(target) }
    }
}

@Composable
private fun AgentRow(item: Agent, on: Boolean, modifier: Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(item.name)
            Text(item.value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (on) Icon(Icons.Default.Check, "Selected", Modifier.padding(start = 12.dp), tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun AgentDialog(item: Agent?, close: () -> Unit, confirm: (Agent) -> Unit) {
    var name by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(item?.name.orEmpty())) }
    var value by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(item?.value.orEmpty())) }
    val clean = value.text.replace('\n', ' ').filter { it in ' '..'~' }.trim()
    AlertDialog(
        onDismissRequest = close,
        title = { Text(if (item == null) "Add user agent" else "Edit user agent") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth().eraseKeys({ name }) { name = it }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(value, { value = it }, Modifier.fillMaxWidth().eraseKeys({ value }) { value = it }, label = { Text("User-Agent") }, minLines = 3, maxLines = 6)
            }
        },
        confirmButton = { TextButton({ confirm(Agent(name.text.trim().ifEmpty { "Custom" }, clean)) }, enabled = clean.isNotEmpty()) { Text("OK") } },
        dismissButton = { TextButton(close) { Text("Cancel") } }
    )
}
