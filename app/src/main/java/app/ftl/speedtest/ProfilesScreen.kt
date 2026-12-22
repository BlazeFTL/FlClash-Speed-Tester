package app.ftl.speedtest

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.DpOffset
import androidx.compose.animation.core.tween
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

fun ago(time: Long): String {
    val m = (System.currentTimeMillis() - time) / 60000
    return when {
        m < 1 -> "now"
        m < 60 -> "${m}m ago"
        m < 1440 -> "${m / 60}h ago"
        m < 43200 -> "${m / 1440}d ago"
        m < 525600 -> "${m / 43200}mo ago"
        else -> "${m / 525600}y ago"
    }
}

@Composable
fun ProfilesScreen(model: SpeedModel, state: LazyListState) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { model.importFiles(it) }
    var adding by remember { mutableStateOf(false) }
    var link by rememberSaveable { mutableStateOf(false) }
    var sorting by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        TopBar("Profiles") {
            Pill {
                IconButton({ model.sync() }) { Icon(Ico.sync, "Update links") }
                IconButton({ sorting = true }, enabled = model.profiles.size > 1) { Icon(Ico.sort, "Sort") }
            }
            Box {
                CircleButton(Ico.addCircle, "Add") { adding = true }
                Menu(adding, { adding = false }, DpOffset((-4).dp, (-52).dp)) {
                    Item("File", Ico.file) { adding = false; picker.launch(arrayOf("*/*")) }
                    Item("Link", Ico.link) { adding = false; link = true }
                }
            }
        }
        if (model.profiles.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Tap + to import YAML or TXT files") }
        }
        val time = ms()
        LazyColumn(state = state, contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(model.profiles, key = { it.id }) { Box(Modifier.animateItem(tween(time), tween(time), tween(time))) { ProfileCard(model, it) } }
        }
    }

    if (link) InputDialog("Add link", "URL", { link = false }) { link = false; model.addLink(it) }
    if (sorting) SortSheet(model.profiles, { sorting = false }, model::reorder)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProfileCard(model: SpeedModel, p: Profile) {
    var menu by remember { mutableStateOf(false) }
    var at by remember { mutableStateOf(Offset.Zero) }
    var dialog by remember { mutableIntStateOf(0) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Box {
        Tile(Modifier.clip(Round).pressAt { at = it }.combinedClickable(onLongClick = { menu = true }) { model.select(p.id) }) {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(p.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(if (p.url.isEmpty()) "Local" else "Remote", style = MaterialTheme.typography.bodyMedium, color = muted)
                }
                Text(ago(p.updated), Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium, color = muted)
                if (p.id == model.selected) {
                    Icon(Icons.Default.CheckCircle, "Selected", Modifier.padding(start = 10.dp).size(28.dp), tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        HeldMenu(menu, at, { menu = false }) {
            Item("Rename", Ico.edit) { menu = false; dialog = 1 }
            if (p.url.isNotEmpty()) Item("Update", Ico.sync) { menu = false; model.sync(p.id) }
            Item("Delete", Ico.trash, danger = true) { menu = false; dialog = 2 }
        }
    }
    if (dialog == 1) InputDialog("Rename", "Name", { dialog = 0 }, p.name) { model.rename(p.id, it); dialog = 0 }
    if (dialog == 2) ConfirmDelete(p.name, { dialog = 0 }) { model.delete(p.id) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SortSheet(profiles: List<Profile>, close: () -> Unit, save: (List<Profile>) -> Unit) {
    val list = remember { profiles.toMutableStateList() }
    var dragging by remember { mutableStateOf("") }
    var offset by remember { mutableFloatStateOf(0f) }
    val px = with(LocalDensity.current) { 56.dp.toPx() }
    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background
    ) {
        Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            CircleButton(Icons.Default.Close, "Cancel", onClick = close)
            Text("Sort profiles", Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            CircleButton(Icons.Default.Check, "Save") { save(list.toList()); close() }
        }
        Tile(Modifier.padding(16.dp).weight(1f, fill = false)) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                list.forEach { p ->
                    key(p.id) {
                        Row(
                            Modifier.fillMaxWidth().height(56.dp)
                                .zIndex(if (dragging == p.id) 1f else 0f)
                                .graphicsLayer { translationY = if (dragging == p.id) offset else 0f }
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .padding(start = 20.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(p.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Icon(
                                Icons.Default.Menu, "Drag",
                                Modifier.pointerInput(p.id) {
                                    detectDragGestures(
                                        onDragStart = { dragging = p.id; offset = 0f },
                                        onDragEnd = { dragging = "" },
                                        onDragCancel = { dragging = "" }
                                    ) { change, amount ->
                                        change.consume()
                                        offset += amount.y
                                        val i = list.indexOfFirst { it.id == p.id }
                                        if (offset > px / 2 && i < list.lastIndex) {
                                            list.add(i + 1, list.removeAt(i))
                                            offset -= px
                                        } else if (offset < -px / 2 && i > 0) {
                                            list.add(i - 1, list.removeAt(i))
                                            offset += px
                                        }
                                    }
                                }.padding(16.dp)
                            )
                        }
                        Line()
                    }
                }
            }
        }
    }
}
