package app.ftl.speedtest

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

private val ACCENTS = listOf(0xFFF34845, 0xFF007AFF, 0xFFC930E0, 0xFFFF2D55, 0xFFFF8D28, 0xFFFFCC00, 0xFF34C759, 0xFF8E8E93).map { it.toInt() }

@Composable
fun ToolsScreen(open: (String) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TopBar("Tools")
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Header("Settings")
            Tile {
                NavRow("Theme", Ico.palette) { open("theme") }
                Line()
                NavRow("Scripts", Icons.Default.Edit) { open("scripts") }
                Line()
                NavRow("Speed test", Icons.Default.Settings) { open("test") }
            }
        }
    }
}

@Composable
private fun NavRow(label: String, icon: ImageVector, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null)
        Text(label, Modifier.weight(1f).padding(start = 16.dp))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
    }
}

@Composable
private fun Swatch(color: Color, selected: Boolean, icon: ImageVector? = null, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).border(2.dp, if (selected) color else Color.Transparent, CircleShape)
            .padding(4.dp).clip(CircleShape).background(color).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        (if (selected) Icons.Default.Check else icon)?.let { Icon(it, null, Modifier.size(18.dp), tint = Color.White) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ThemeScreen(model: SpeedModel, back: () -> Unit) {
    val look = model.look
    var custom by remember { mutableStateOf(false) }
    var scale by remember(look.scale) { mutableFloatStateOf(look.scale) }
    Page("Theme", back) {
        Header("Theme mode")
        Choices(listOf("Auto", "Light", "Dark"), look.mode) { model.updateLook(look.copy(mode = it)) }
        Header("Pure black mode")
        Choices(listOf("Standard", "Pure black"), if (look.black) 1 else 0) { model.updateLook(look.copy(black = it == 1)) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Header("Theme color", Modifier.weight(1f))
            CircleButton(Icons.Default.Refresh, "Reset color") { model.updateLook(look.copy(color = BLUE)) }
        }
        Tile {
            FlowRow(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (Build.VERSION.SDK_INT >= 31) {
                    Swatch(systemAccent(isDark(look)), look.color == 0, Ico.dropper) { model.updateLook(look.copy(color = 0)) }
                }
                ACCENTS.forEach { Swatch(Color(it), look.color == it) { model.updateLook(look.copy(color = it)) } }
                if (look.color != 0 && look.color !in ACCENTS) Swatch(Color(look.color), true) {}
                CircleButton(Icons.Default.Add, "Custom color") { custom = true }
            }
        }
        Header("Bottom bar")
        Choices(listOf("Floating", "Docked"), if (look.floating) 0 else 1) { model.updateLook(look.copy(floating = it == 0)) }
        Header("Tab animation")
        Choices(listOf("Slide", "Fade"), if (look.slide) 0 else 1) { model.updateLook(look.copy(slide = it == 0)) }
        Header("Text scaling")
        Choices(listOf("Follow system", "Custom"), if (look.scale > 0f) 1 else 0) { model.updateLook(look.copy(scale = if (it == 0) 0f else 1f)) }
        if (look.scale > 0f) Tile {
            Column(Modifier.padding(20.dp)) {
                Text("${(scale * 100).roundToInt()}%")
                Slider(scale, { scale = it }, valueRange = 0.8f..1.4f, steps = 11, onValueChangeFinished = { model.updateLook(look.copy(scale = scale)) })
            }
        }
    }
    if (custom) InputDialog("Custom color", "Hex, like 7B4DFF", { custom = false }) { text ->
        val hex = text.removePrefix("#")
        val rgb = hex.toIntOrNull(16)
        if (hex.length == 6 && rgb != null) model.updateLook(look.copy(color = rgb or (0xFF shl 24)))
        custom = false
    }
}

@Composable
fun TestScreen(model: SpeedModel, back: () -> Unit) {
    var urls by rememberSaveable { mutableStateOf(model.urls) }
    var connections by rememberSaveable { mutableStateOf(model.connections.toString()) }
    var seconds by rememberSaveable { mutableStateOf(model.seconds.toString()) }
    var hide by rememberSaveable { mutableStateOf(model.hideTimeout) }
    val done = {
        model.save(urls, seconds.toIntOrNull() ?: 10, connections.toIntOrNull() ?: 8, hide)
        back()
    }
    BackHandler(onBack = done)
    val number = KeyboardOptions(keyboardType = KeyboardType.Number)
    Page("Speed test", done) {
        Tile {
            Row(
                Modifier.fillMaxWidth().toggleable(value = hide, role = Role.Switch, onValueChange = { hide = it }).padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Hide timeout proxies", Modifier.weight(1f))
                Switch(checked = hide, onCheckedChange = null)
            }
        }
        OutlinedTextField(urls, { urls = it }, Modifier.fillMaxWidth(), label = { Text("Test file links, one per line") })
        OutlinedTextField(connections, { connections = it.filter(Char::isDigit) }, Modifier.fillMaxWidth(), label = { Text("Connections") }, keyboardOptions = number)
        OutlinedTextField(seconds, { seconds = it.filter(Char::isDigit) }, Modifier.fillMaxWidth(), label = { Text("Seconds per proxy") }, keyboardOptions = number)
    }
}

@Composable
fun ScriptsScreen(model: SpeedModel, back: () -> Unit, edit: (Int) -> Unit) {
    BackHandler(onBack = back)
    Page("Scripts", back, actions = { CircleButton(Icons.Default.Add, "Add script") { edit(model.scripts.size) } }) {
        if (model.scripts.isEmpty()) Text("Tap + to add a script", Modifier.padding(16.dp))
        model.scripts.forEachIndexed { i, script ->
            Tile(Modifier.clip(Round).clickable { edit(i) }) {
                Row(Modifier.padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(script.name, Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.titleMedium)
                    Switch(checked = script.on, onCheckedChange = { on ->
                        model.updateScripts(model.scripts.mapIndexed { j, s -> if (j == i) s.copy(on = on) else s })
                    })
                }
            }
        }
    }
}
