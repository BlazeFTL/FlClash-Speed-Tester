package app.ftl.speedtest

import androidx.compose.animation.core.tween
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val model: SpeedModel = viewModel()
            val dark = isDark(model.look)
            LaunchedEffect(dark) {
                val bar = SystemBarStyle.auto(0, 0) { dark }
                enableEdgeToEdge(bar, bar)
            }
            AppTheme(model.look) { App(model) }
        }
    }
}

@Composable
private fun App(model: SpeedModel) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var page by rememberSaveable { mutableStateOf("") }
    var editing by rememberSaveable { mutableIntStateOf(0) }
    val profiles = rememberLazyListState()
    val proxies = rememberLazyListState()
    val view = LocalView.current
    SideEffect { view.keepScreenOn = model.busy }
    val home = { page = "" }

    val time = ms()
    fun depth(p: String) = if (p == "") 0 else if (p == "editor") 2 else 1
    AnimatedContent(
        targetState = page,
        transitionSpec = {
            val way = if (depth(targetState) > depth(initialState)) 1 else -1
            slideInHorizontally(tween(time)) { it * way / 4 } + fadeIn(tween(time)) togetherWith
                slideOutHorizontally(tween(time)) { -it * way / 4 } + fadeOut(tween(time / 2))
        },
        label = "page"
    ) { shown ->
    when (shown) {
        "theme" -> {
            BackHandler(onBack = home)
            ThemeScreen(model, home)
        }
        "test" -> TestScreen(model, home)
        "agent" -> AgentScreen(model, home)
        "scripts" -> ScriptsScreen(model, { model.applyScripts(); page = "" }) { editing = it; page = "editor" }
        "editor" -> EditorScreen(model, editing) { page = "scripts" }
        else -> Column(Modifier.fillMaxSize()) {
            BackHandler(enabled = tab != 0) { tab = 0 }
            AnimatedContent(
                targetState = tab,
                modifier = Modifier.weight(1f),
                transitionSpec = {
                    if (model.look.slide) {
                        val way = if (targetState > initialState) 1 else -1
                        slideInHorizontally(tween(time)) { it * way } togetherWith slideOutHorizontally(tween(time)) { -it * way }
                    } else {
                        fadeIn(tween(time)) togetherWith fadeOut(tween(time))
                    }
                },
                label = "tab"
            ) {
                when (it) {
                    0 -> ProfilesScreen(model, profiles)
                    1 -> ProxiesScreen(model, proxies)
                    else -> ToolsScreen { next -> page = next }
                }
            }
            BottomBar(tab, model.look.floating) { tab = it }
        }
    }
    }
}

@Composable
private fun BottomBar(tab: Int, floating: Boolean, select: (Int) -> Unit) {
    val items = listOf("Profiles" to Ico.profiles, "Proxies" to Ico.globe, "Tools" to Ico.tools)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Surface(
            modifier = if (floating) Modifier.navigationBarsPadding().padding(horizontal = 32.dp, vertical = 8.dp).widthIn(max = 420.dp) else Modifier,
            shape = if (floating) CircleShape else RectangleShape,
            color = MaterialTheme.colorScheme.surfaceContainer,
            shadowElevation = if (floating) 6.dp else 0.dp
        ) {
            Row((if (floating) Modifier else Modifier.navigationBarsPadding()).fillMaxWidth().padding(4.dp)) {
                items.forEachIndexed { i, (label, icon) ->
                    val color by animateColorAsState(if (i == tab) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, tween(ms()), label = "tint")
                    val pill by animateColorAsState(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (i == tab) 1f else 0f), tween(ms()), label = "pill")
                    Column(
                        Modifier.weight(1f).clip(CircleShape)
                            .background(pill)
                            .selectable(i == tab, role = Role.Tab) { select(i) }
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(icon, null, tint = color)
                        Text(label, color = color, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}
