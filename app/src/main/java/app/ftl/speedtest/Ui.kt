package app.ftl.speedtest

import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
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

data class Look(val mode: Int = 0, val black: Boolean = false, val color: Int = BLUE, val floating: Boolean = true, val slide: Boolean = true, val scale: Float = 0f, val speed: Float = 1f, val bar: Int = 0)

val LocalSpeed = compositionLocalOf { 1f }

@Composable
fun ms(): Int = LocalSpeed.current.let { if (it <= 0f) 0 else (300 / it).toInt() }

val Round = RoundedCornerShape(26.dp)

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
    CompositionLocalProvider(LocalSpeed provides look.speed, LocalDensity provides Density(density.density, if (look.scale > 0f) look.scale else 1f)) {
        MaterialTheme(scheme) { Surface(Modifier.fillMaxSize(), color = base, content = content) }
    }
}

private fun icon(d: String) = ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
    .addPath(PathParser().parsePathString(d).toNodes(), fill = SolidColor(Color.Black))
    .build()

private fun line(d: String) = ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
    .addPath(PathParser().parsePathString(d).toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    .build()

object Ico {
    val edit = line("M4 20l1-5L16 4a2.1 2.1 0 0 1 3 0l1 1a2.1 2.1 0 0 1 0 3L9 19zM14 6l4 4")
    val swap = line("M4 8h15M15 4l4 4l-4 4M20 16H5M9 12l-4 4l4 4")
    val trash = line("M4 7h16M10 11v6M14 11v6M6 7l1 13h10l1-13M9 7V4h6v3")
    val script = line("M12 5H6a2 2 0 0 0-2 2v11a2 2 0 0 0 2 2h11a2 2 0 0 0 2-2v-6M17 4l3 3l-8 8H9v-3z")
    val chevron = line("M9 6l6 6l-6 6")
    val stop = line("M7 7h10v10H7z")
    val radar = line("M12 12l6-6M19 8a9 9 0 1 1-3-3M15.5 10a4 4 0 1 1-2-1.7")
    val sync = line("M20 11a8 8 0 0 0-14-5L4 8M4 4v4h4M4 13a8 8 0 0 0 14 5l2-2M20 20v-4h-4")
    val addCircle = line("M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18M12 8v8M8 12h8")
    val sun = icon("M12 7a5 5 0 1 0 0 10a5 5 0 1 0 0-10zM11 1h2v4h-2zM11 19h2v4h-2zM1 11h4v2H1zM19 11h4v2h-4zM4.2 5.6l1.4-1.4 2.5 2.5-1.4 1.4zM15.9 17.3l1.4-1.4 2.5 2.5-1.4 1.4zM4.2 18.4l2.5-2.5 1.4 1.4-2.5 2.5zM15.9 6.7l2.5-2.5 1.4 1.4-2.5 2.5z")
    val screen = icon("M3 3h18c1.1 0 2 .9 2 2v11c0 1.1-.9 2-2 2h-7v2h3v2H7v-2h3v-2H3c-1.1 0-2-.9-2-2V5c0-1.1.9-2 2-2zM3 5v11h18V5z")
    val layers = icon("M12 2l10 6-10 6L2 8zM4 12l8 4.8 8-4.8 2 1.2-10 6-10-6z")
    val motion = icon("M15 5a7 7 0 1 0 0 14a7 7 0 1 0 0-14zM15 7a5 5 0 1 1 0 10a5 5 0 1 1 0-10zM2 7h5v2H2zM1 11h5v2H1zM2 15h5v2H2z")
    val timer = icon("M9 1h6v2H9zM12 4a9 9 0 1 0 0 18a9 9 0 1 0 0-18zM13 14h-2V8h2z")
    val bolt = line("M13 3L5 14h6l-1 7l8-11h-6z")
    val profiles = icon("M14 2H6c-1.1 0-2 .9-2 2v16c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V8l-6-6zM16 18H8v-2h8v2zM16 14H8v-2h8v2zM13 9V3.5L18.5 9H13z")
    val globe = icon("M11.99 2C6.47 2 2 6.48 2 12s4.47 10 9.99 10C17.52 22 22 17.52 22 12S17.52 2 11.99 2zM18.92 8h-2.95c-.32-1.25-.78-2.45-1.38-3.56 1.84.63 3.37 1.91 4.33 3.56zM12 4.04c.83 1.2 1.48 2.53 1.91 3.96h-3.82c.43-1.43 1.08-2.76 1.91-3.96zM4.26 14C4.1 13.36 4 12.69 4 12s.1-1.36.26-2h3.38c-.08.66-.14 1.32-.14 2s.06 1.34.14 2H4.26zM5.08 16h2.95c.32 1.25.78 2.45 1.38 3.56-1.84-.63-3.37-1.9-4.33-3.56zM8.03 8H5.08c.96-1.66 2.49-2.93 4.33-3.56C8.81 5.55 8.35 6.75 8.03 8zM12 19.96c-.83-1.2-1.48-2.53-1.91-3.96h3.82c-.43 1.43-1.08 2.76-1.91 3.96zM14.34 14H9.66c-.09-.66-.16-1.32-.16-2s.07-1.35.16-2h4.68c.09.65.16 1.32.16 2s-.07 1.34-.16 2zM14.59 19.56c.6-1.11 1.06-2.31 1.38-3.56h2.95c-.96 1.65-2.49 2.93-4.33 3.56zM16.36 14c.08-.66.14-1.32.14-2s-.06-1.34-.14-2h3.38c.16.64.26 1.31.26 2s-.1 1.36-.26 2h-3.38z")
    val tools = icon("M10 16v-1H3v4c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2v-4h-7v1h-4zM20 7h-4V5l-2-2h-4L8 5v2H4c-1.1 0-2 .9-2 2v3c0 1.1.9 2 2 2h6v-2h4v2h6c1.1 0 2-.9 2-2V9c0-1.1-.9-2-2-2zM14 7h-4V5h4v2z")
    val save = line("M5 4h11l3 3v13H5zM8 4v5h7V4M8 20v-6h8v6")
    val history = line("M4 4v5h5M4.5 9a8 8 0 1 1-.5 4M12 8v5l3 2")
    val sort = line("M4 6h16M4 12h11M4 18h6")
    val file = line("M8 3h6l5 5v10a3 3 0 0 1-3 3H8a3 3 0 0 1-3-3V6a3 3 0 0 1 3-3M14 3v3a2 2 0 0 0 2 2h3M12 17v-6M9.5 13.5L12 11l2.5 2.5")
    val link = line("M7 19a4.5 4.5 0 0 1-1-8.9a6 6 0 0 1 11.8-.6A4.8 4.8 0 0 1 17 19zM12 10v6M9.5 13.5L12 16l2.5-2.5")
    val palette = line("M20 4l-9 9M14 4l6 0l0 6M9 13c-3 0-3 3-3 4s-1 3-3 3c3 1 9 1 9-4")
    val dropper = icon("M20.71 5.63l-2.34-2.34c-.39-.39-1.02-.39-1.41 0l-3.12 3.12-1.93-1.91-1.41 1.41 1.42 1.42L3 16.25V21h4.75l8.92-8.92 1.42 1.42 1.41-1.41-1.92-1.92 3.12-3.12c.4-.4.4-1.03.01-1.42zM6.92 19L5 17.08l8.06-8.06 1.92 1.92L6.92 19z")
    val undo = line("M9 6L4 11l5 5M4 11h11a5 5 0 0 1 0 10h-2")
    val redo = line("M15 6l5 5l-5 5M20 11H9a5 5 0 0 0 0 10h2")
    val textSize = line("M3 6h11M8.5 6v13M13 12h8M17 12v7")
    val wrap = line("M4 6h16M4 12h14a3 3 0 0 1 0 6h-5M15 15l-3 3l3 3M4 18h4")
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
        modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp).height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (back != null) CircleButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onClick = back)
        Text(
            title,
            Modifier.weight(1f).padding(start = if (back != null) 8.dp else 0.dp).clickable(enabled = onTitle != null) { onTitle?.invoke() },
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis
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
                .statusBarsPadding().padding(top = 72.dp).padding(horizontal = 20.dp, vertical = 14.dp),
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
fun Menu(open: Boolean, close: () -> Unit, offset: DpOffset = DpOffset.Zero, content: @Composable ColumnScope.() -> Unit) =
    DropdownMenu(
        open, close, Modifier.widthIn(min = 164.dp), offset,
        shape = Round, containerColor = MaterialTheme.colorScheme.surfaceContainer, shadowElevation = 8.dp, content = content
    )

@Composable
fun Item(label: String, icon: ImageVector, enabled: Boolean = true, danger: Boolean = false, onClick: () -> Unit) {
    val tint = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    DropdownMenuItem(
        { Text(label, style = MaterialTheme.typography.bodyLarge) }, onClick, Modifier.height(44.dp),
        leadingIcon = { Icon(icon, null, Modifier.size(20.dp)) }, enabled = enabled,
        colors = MenuDefaults.itemColors(textColor = tint, leadingIconColor = tint),
        contentPadding = PaddingValues(horizontal = 20.dp)
    )
}

private fun TextFieldValue.erase(forward: Boolean): TextFieldValue {
    var from = selection.min
    var to = selection.max
    if (from == to) {
        if (forward) {
            if (to < text.length) to += Character.charCount(text.codePointAt(to))
        } else if (from > 0) from -= Character.charCount(text.codePointBefore(from))
    }
    return TextFieldValue(text.removeRange(from, to), TextRange(from))
}

fun Modifier.eraseKeys(value: () -> TextFieldValue, change: (TextFieldValue) -> Unit) = onPreviewKeyEvent {
    val delete = it.key == Key.Backspace || it.key == Key.Delete
    if (!delete || it.isCtrlPressed || (!it.isShiftPressed && value().selection.collapsed)) false
    else {
        if (it.type == KeyEventType.KeyDown) change(value().erase(it.key == Key.Delete))
        true
    }
}

fun Modifier.pressAt(set: (Offset) -> Unit) = pointerInput(Unit) {
    awaitEachGesture { set(awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).position) }
}

@Composable
fun HeldMenu(open: Boolean, at: Offset, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) =
    Box(Modifier.offset { IntOffset(at.x.toInt(), at.y.toInt()) }) { Menu(open, close, content = content) }

@Composable
fun InputDialog(title: String, label: String, close: () -> Unit, initial: String = "", confirm: (String) -> Unit) {
    var value by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(initial)) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(title) },
        text = { OutlinedTextField(value, { value = it }, Modifier.fillMaxWidth().eraseKeys({ value }) { value = it }, label = { Text(label) }, singleLine = true) },
        confirmButton = { TextButton({ confirm(value.text.trim()) }, enabled = value.text.isNotBlank()) { Text("OK") } },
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

val BARS = listOf("MD3", "Wavy", "Snake", "Segments")

@Composable
fun Bar(value: Float, style: Int, modifier: Modifier = Modifier) {
    val speed = LocalSpeed.current
    val moving by rememberInfiniteTransition(label = "bar").animateFloat(
        0f, 1f, infiniteRepeatable(tween(if (speed > 0f) (1000 / speed).toInt() else 1000, easing = LinearEasing), RepeatMode.Restart), label = "phase"
    )
    val phase = if (speed > 0f) moving else 0f
    val main = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.primaryContainer
    Canvas(modifier.fillMaxWidth().height(14.dp)) {
        val thick = 4.dp.toPx()
        val cap = thick / 2
        val y = size.height / 2
        val width = size.width - thick
        val from = cap + if (value < 0) (phase * 1.4f - 0.4f).coerceAtLeast(0f) * width else 0f
        val to = cap + (if (value < 0) (phase * 1.4f).coerceAtMost(1f) else value.coerceIn(0f, 1f)) * width
        val end = size.width - cap
        fun flat(c: Color, a: Float, b: Float) {
            if (b > a) drawLine(c, Offset(a, y), Offset(b, y), thick, StrokeCap.Round)
        }
        fun wave(a: Float, b: Float, length: Float, high: Float) {
            if (b <= a) return
            val path = Path()
            fun at(x: Float) = y + high * kotlin.math.sin((x / length - phase) * 6.2832f)
            path.moveTo(a, at(a))
            var x = a + 1f
            while (x < b) {
                path.lineTo(x, at(x))
                x += 1f
            }
            path.lineTo(b, at(b))
            drawPath(path, main, style = Stroke(thick, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        val gap = 4.dp.toPx() + thick
        when (style) {
            1 -> {
                val flatten = value >= 0 && (value <= 0.1f || value >= 0.95f)
                flat(track, to + gap, end)
                flat(track, cap, from - gap)
                wave(from, to, 40.dp.toPx(), if (flatten) 0f else 3.dp.toPx())
            }
            2 -> {
                flat(track, 0f, size.width)
                val tail = if (value < 0) from else 0f
                wave(tail, to, 18.dp.toPx(), 3.5.dp.toPx())
                val head = y + 3.5.dp.toPx() * kotlin.math.sin((to / 18.dp.toPx() - phase) * 6.2832f)
                drawCircle(main, thick, Offset(to, head))
                drawCircle(Color.White, thick / 3, Offset(to + thick / 4, head - thick / 4))
            }
            3 -> for (i in 0 until 20) {
                val a = size.width * i / 20
                flat(if (a >= from && a < to) main else track, a + thick / 2, a + size.width / 20 - thick)
            }
            else -> {
                flat(track, to + gap, end)
                flat(track, cap, from - gap)
                flat(main, from, to)
            }
        }
    }
}
