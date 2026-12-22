package app.ftl.speedtest

import androidx.compose.animation.core.tween
import androidx.compose.animation.animateColorAsState
import android.os.Build
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp

const val BLUE = 0xFF007AFF.toInt()

data class Look(val mode: Int = 0, val black: Boolean = false, val color: Int = BLUE, val floating: Boolean = true, val slide: Boolean = true, val scale: Float = 0f, val speed: Float = 1f)

val LocalSpeed = compositionLocalOf { 1f }

@Composable
fun ms(): Int = LocalSpeed.current.let { if (it <= 0f) 0 else (300 / it).toInt() }

val Round = RoundedCornerShape(24.dp)

@Composable
fun isDark(look: Look) = when (look.mode) {
    1 -> false
    2 -> true
    else -> isSystemInDarkTheme()
}

@Composable
fun systemAccent(dark: Boolean): Color {
    val context = LocalContext.current
    return if (Build.VERSION.SDK_INT >= 31) (if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)).primary else Color(BLUE)
}

@Composable
fun AppTheme(look: Look, content: @Composable () -> Unit) {
    val dark = isDark(look)
    val accent = if (look.color == 0) systemAccent(dark) else Color(look.color)
    val back = if (!dark) Color(0xFFEFEDF0) else if (look.black) Color.Black else Color(0xFF121214)
    val card = if (!dark) Color(0xFFFBF8FA) else if (look.black) Color(0xFF111113) else Color(0xFF1F1F23)
    val text = if (dark) Color(0xFFE8E8EC) else Color(0xFF16181D)
    val muted = if (dark) Color(0xFF9C9CA6) else Color(0xFF66697A)
    val track = if (dark) Color(0xFF38383F) else Color(0xFFE4E2E6)
    val soft = accent.copy(alpha = if (dark) 0.24f else 0.12f).compositeOver(card)
    val time = if (look.speed <= 0f) 0 else (300 / look.speed).toInt()
    val main by animateColorAsState(accent, tween(time), label = "accent")
    val base by animateColorAsState(back, tween(time), label = "back")
    val tile by animateColorAsState(card, tween(time), label = "card")
    val scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = main, onPrimary = if (accent.luminance() > 0.55f) Color.Black else Color.White,
        primaryContainer = soft, onPrimaryContainer = text, secondaryContainer = soft, onSecondaryContainer = text,
        background = base, onBackground = text, surface = base, onSurface = text,
        surfaceVariant = track, onSurfaceVariant = muted, outline = muted, outlineVariant = track,
        surfaceContainerLowest = tile, surfaceContainerLow = tile, surfaceContainer = tile,
        surfaceContainerHigh = tile, surfaceContainerHighest = track
    )
    val density = LocalDensity.current
    CompositionLocalProvider(LocalSpeed provides look.speed, LocalDensity provides Density(density.density, if (look.scale > 0f) look.scale else density.fontScale)) {
        MaterialTheme(scheme) { Surface(Modifier.fillMaxSize(), color = base, content = content) }
    }
}

private fun icon(d: String) = ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
    .addPath(PathParser().parsePathString(d).toNodes(), fill = SolidColor(Color.Black))
    .build()

object Ico {
    val sync = icon("M12 4V1L8 5l4 4V6c3.31 0 6 2.69 6 6 0 1.01-.25 1.97-.7 2.8l1.46 1.46C19.54 15.03 20 13.57 20 12c0-4.42-3.58-8-8-8zM12 18c-3.31 0-6-2.69-6-6 0-1.01.25-1.97.7-2.8L5.24 7.74C4.46 8.97 4 10.43 4 12c0 4.42 3.58 8 8 8v3l4-4-4-4v3z")
    val addCircle = icon("M11 7h2v4h4v2h-4v4h-2v-4H7v-2h4zM12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zM12 20c-4.41 0-8-3.59-8-8s3.59-8 8-8 8 3.59 8 8-3.59 8-8 8z")
    val sun = icon("M12 7a5 5 0 1 0 0 10a5 5 0 1 0 0-10zM11 1h2v4h-2zM11 19h2v4h-2zM1 11h4v2H1zM19 11h4v2h-4zM4.2 5.6l1.4-1.4 2.5 2.5-1.4 1.4zM15.9 17.3l1.4-1.4 2.5 2.5-1.4 1.4zM4.2 18.4l2.5-2.5 1.4 1.4-2.5 2.5zM15.9 6.7l2.5-2.5 1.4 1.4-2.5 2.5z")
    val screen = icon("M3 3h18c1.1 0 2 .9 2 2v11c0 1.1-.9 2-2 2h-7v2h3v2H7v-2h3v-2H3c-1.1 0-2-.9-2-2V5c0-1.1.9-2 2-2zM3 5v11h18V5z")
    val layers = icon("M12 2l10 6-10 6L2 8zM4 12l8 4.8 8-4.8 2 1.2-10 6-10-6z")
    val motion = icon("M15 5a7 7 0 1 0 0 14a7 7 0 1 0 0-14zM15 7a5 5 0 1 1 0 10a5 5 0 1 1 0-10zM2 7h5v2H2zM1 11h5v2H1zM2 15h5v2H2z")
    val timer = icon("M9 1h6v2H9zM12 4a9 9 0 1 0 0 18a9 9 0 1 0 0-18zM13 14h-2V8h2z")
    val bolt = icon("M7 2v11h3v9l7-12h-4l4-8z")
    val profiles = icon("M14 2H6c-1.1 0-2 .9-2 2v16c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V8l-6-6zM16 18H8v-2h8v2zM16 14H8v-2h8v2zM13 9V3.5L18.5 9H13z")
    val globe = icon("M11.99 2C6.47 2 2 6.48 2 12s4.47 10 9.99 10C17.52 22 22 17.52 22 12S17.52 2 11.99 2zM18.92 8h-2.95c-.32-1.25-.78-2.45-1.38-3.56 1.84.63 3.37 1.91 4.33 3.56zM12 4.04c.83 1.2 1.48 2.53 1.91 3.96h-3.82c.43-1.43 1.08-2.76 1.91-3.96zM4.26 14C4.1 13.36 4 12.69 4 12s.1-1.36.26-2h3.38c-.08.66-.14 1.32-.14 2s.06 1.34.14 2H4.26zM5.08 16h2.95c.32 1.25.78 2.45 1.38 3.56-1.84-.63-3.37-1.9-4.33-3.56zM8.03 8H5.08c.96-1.66 2.49-2.93 4.33-3.56C8.81 5.55 8.35 6.75 8.03 8zM12 19.96c-.83-1.2-1.48-2.53-1.91-3.96h3.82c-.43 1.43-1.08 2.76-1.91 3.96zM14.34 14H9.66c-.09-.66-.16-1.32-.16-2s.07-1.35.16-2h4.68c.09.65.16 1.32.16 2s-.07 1.34-.16 2zM14.59 19.56c.6-1.11 1.06-2.31 1.38-3.56h2.95c-.96 1.65-2.49 2.93-4.33 3.56zM16.36 14c.08-.66.14-1.32.14-2s-.06-1.34-.14-2h3.38c.16.64.26 1.31.26 2s-.1 1.36-.26 2h-3.38z")
    val tools = icon("M10 16v-1H3v4c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2v-4h-7v1h-4zM20 7h-4V5l-2-2h-4L8 5v2H4c-1.1 0-2 .9-2 2v3c0 1.1.9 2 2 2h6v-2h4v2h6c1.1 0 2-.9 2-2V9c0-1.1-.9-2-2-2zM14 7h-4V5h4v2z")
    val sort = icon("M3 6h18v2H3zM3 11h12v2H3zM3 16h6v2H3z")
    val file = icon("M14 2H6c-1.1 0-2 .9-2 2v16c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V8l-6-6zM18 20H6V4h7v5h5v11zM8 15l1.4 1.4L11 14.8V19h2v-4.2l1.6 1.6L16 15l-4-4z")
    val link = icon("M19.35 10.04C18.67 6.59 15.64 4 12 4 9.11 4 6.6 5.64 5.35 8.04 2.34 8.36 0 10.91 0 14c0 3.31 2.69 6 6 6h13c2.76 0 5-2.24 5-5 0-2.64-2.05-4.78-4.65-4.96zM17 13l-5 5-5-5h3V9h4v4h3z")
    val palette = icon("M12 3c-4.97 0-9 4.03-9 9s4.03 9 9 9c.83 0 1.5-.67 1.5-1.5 0-.39-.15-.74-.39-1.01-.23-.26-.38-.61-.38-.99 0-.83.67-1.5 1.5-1.5H16c2.76 0 5-2.24 5-5 0-4.42-4.03-8-9-8zM6.5 12c-.83 0-1.5-.67-1.5-1.5S5.67 9 6.5 9 8 9.67 8 10.5 7.33 12 6.5 12zM9.5 8C8.67 8 8 7.33 8 6.5S8.67 5 9.5 5s1.5.67 1.5 1.5S10.33 8 9.5 8zM14.5 8c-.83 0-1.5-.67-1.5-1.5S13.67 5 14.5 5s1.5.67 1.5 1.5S15.33 8 14.5 8zM17.5 12c-.83 0-1.5-.67-1.5-1.5S16.67 9 17.5 9s1.5.67 1.5 1.5-.67 1.5-1.5 1.5z")
    val dropper = icon("M20.71 5.63l-2.34-2.34c-.39-.39-1.02-.39-1.41 0l-3.12 3.12-1.93-1.91-1.41 1.41 1.42 1.42L3 16.25V21h4.75l8.92-8.92 1.42 1.42 1.41-1.41-1.92-1.92 3.12-3.12c.4-.4.4-1.03.01-1.42zM6.92 19L5 17.08l8.06-8.06 1.92 1.92L6.92 19z")
    val undo = icon("M12.5 8c-2.65 0-5.05.99-6.9 2.6L2 7v9h9l-3.62-3.62c1.39-1.16 3.16-1.88 5.12-1.88 3.54 0 6.55 2.31 7.6 5.5l2.37-.78C21.08 11.03 17.15 8 12.5 8z")
    val redo = icon("M18.4 10.6C16.55 8.99 14.15 8 11.5 8c-4.65 0-8.58 3.03-9.96 7.22L3.9 16c1.05-3.19 4.05-5.5 7.6-5.5 1.95 0 3.73.72 5.12 1.88L13 16h9V7l-3.6 3.6z")
    val textSize = icon("M9 4v3h5v12h3V7h5V4H9zM3 12h3v7h3v-7h3V9H3v3z")
    val wrap = icon("M4 19h6v-2H4v2zM20 5H4v2h16V5zM17 11H4v2h13.25c1.1 0 2 .9 2 2s-.9 2-2 2H15v-2l-3 3 3 3v-2h2c2.21 0 4-1.79 4-4s-1.79-4-4-4z")
}

@Composable
fun Tile(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.surfaceContainer, content: @Composable ColumnScope.() -> Unit) =
    Surface(modifier.fillMaxWidth(), Round, color) { Column(content = content) }

@Composable
fun CircleButton(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) =
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainer) {
        IconButton(onClick, enabled = enabled) { Icon(icon, label) }
    }

@Composable
fun Pill(content: @Composable RowScope.() -> Unit) =
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainer) { Row(content = content) }

@Composable
fun TopBar(title: String, modifier: Modifier = Modifier, back: (() -> Unit)? = null, onTitle: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp, vertical = 12.dp).height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (back != null) CircleButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onClick = back)
        Text(
            title,
            Modifier.weight(1f).padding(start = if (back != null) 8.dp else 0.dp).clickable(enabled = onTitle != null) { onTitle?.invoke() },
            style = if (back == null) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        actions()
    }
}

@Composable
fun Page(title: String, back: () -> Unit, actions: @Composable RowScope.() -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    val base = MaterialTheme.colorScheme.background
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().imePadding().navigationBarsPadding().verticalScroll(rememberScrollState())
                .statusBarsPadding().padding(top = 72.dp).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
        TopBar(title, Modifier.background(Brush.verticalGradient(0f to base, 0.7f to base.copy(alpha = 0.92f), 1f to Color.Transparent)), back, actions = actions)
    }
}

@Composable
fun Header(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null) =
    Row(modifier.padding(start = 16.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        val muted = MaterialTheme.colorScheme.onSurfaceVariant
        icon?.let { Icon(it, null, Modifier.padding(end = 12.dp).size(22.dp), tint = muted) }
        Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = muted)
    }

@Composable
fun Line() = HorizontalDivider(Modifier.padding(horizontal = 20.dp))

@Composable
fun Choices(items: List<String>, selected: Int, lead: (@Composable (Int) -> Unit)? = null, pick: (Int) -> Unit) = Tile {
    items.forEachIndexed { i, label ->
        if (i > 0) Line()
        Row(
            Modifier.fillMaxWidth().selectable(selected == i, role = Role.RadioButton) { pick(i) }.height(58.dp).padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            lead?.let { it(i); Spacer(Modifier.width(16.dp)) }
            Text(label, Modifier.weight(1f))
            if (selected == i) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
fun Menu(open: Boolean, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) =
    MaterialTheme(shapes = MaterialTheme.shapes.copy(extraSmall = Round)) {
        DropdownMenu(open, close, content = content)
    }

@Composable
fun Item(label: String, icon: ImageVector, enabled: Boolean = true, onClick: () -> Unit) =
    DropdownMenuItem({ Text(label) }, onClick, leadingIcon = { Icon(icon, null) }, enabled = enabled)

@Composable
fun InputDialog(title: String, label: String, close: () -> Unit, initial: String = "", confirm: (String) -> Unit) {
    var value by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(title) },
        text = { OutlinedTextField(value, { value = it }, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true) },
        confirmButton = { TextButton({ confirm(value.trim()) }, enabled = value.isNotBlank()) { Text("OK") } },
        dismissButton = { TextButton(close) { Text("Cancel") } }
    )
}

@Composable
fun ConfirmDelete(name: String, close: () -> Unit, confirm: () -> Unit) = AlertDialog(
    onDismissRequest = close,
    title = { Text("Delete $name?") },
    text = { Text("This cannot be undone.") },
    confirmButton = { TextButton({ close(); confirm() }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
    dismissButton = { TextButton(close) { Text("Cancel") } }
)
