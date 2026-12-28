package lamp.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : ComponentActivity() {
    private val model: AppViewModel by viewModels()
    private val windowFocused = mutableStateOf(true)

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        windowFocused.value = hasFocus
        if (!hasFocus) model.onWindowFocusLost()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val vm: AppViewModel = model
            val owner = LocalLifecycleOwner.current
            var foreground by remember { mutableStateOf(true) }
            DisposableEffect(owner) {
                val obs = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_START -> { foreground = true; vm.onAppForegrounded() }
                        Lifecycle.Event.ON_STOP -> { foreground = false; vm.onAppBackgrounded() }
                        else -> {}
                    }
                }
                owner.lifecycle.addObserver(obs)
                onDispose { owner.lifecycle.removeObserver(obs) }
            }
            // Status/navigation bar icons follow the app theme (white icons on the light theme were unreadable).
            LaunchedEffect(vm.darkTheme) {
                val bars = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
                bars.isAppearanceLightStatusBars = !vm.darkTheme
                bars.isAppearanceLightNavigationBars = !vm.darkTheme
            }
            LampTheme(vm.darkTheme) {
                LampApp(vm, foreground && windowFocused.value)
            }
        }
    }
}

private enum class Tab(val title: String, val icon: ImageVector) {
    HOME("Главная", Icons.Filled.Home),
    EFFECTS("Эффекты", Icons.Filled.Lightbulb),
    DRAW("Рисование", Icons.Filled.Edit),
    MORE("Ещё", Icons.Filled.MoreHoriz),
}

@Composable
private fun LampApp(vm: AppViewModel, foreground: Boolean) {
    var tab by rememberSaveable { mutableStateOf(Tab.HOME.ordinal) }
    // -1 = no effect screen open; otherwise the effect id shown full screen
    var openEffect by rememberSaveable { mutableStateOf(-1) }
    val snack = remember { SnackbarHostState() }

    LaunchedEffect(vm.message) {
        val m = vm.message
        if (m != null) snack.showSnackbar(m)
    }

    val open: (Int) -> Unit = { id ->
        vm.selectEffect(id)
        openEffect = id
    }

    BackHandler(enabled = openEffect >= 0) { openEffect = -1 }
    BackHandler(enabled = openEffect < 0 && Tab.values()[tab] == Tab.DRAW) {
        vm.exitDrawing()
        tab = Tab.HOME.ordinal
    }

    // If the lamp switches effect on its own (body button, favorites cycle, another phone),
    // the open effect screen follows it once instead of showing stale controls.
    LaunchedEffect(vm.lamp.currentEffectId) {
        val open = openEffect
        if (open >= 0 && open != vm.lamp.currentEffectId) openEffect = vm.lamp.currentEffectId
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            if (vm.pendingDrawingExits.isNotEmpty()) {
                Text("Выход из рисования не подтверждён. Ламп: ${vm.pendingDrawingExits.size}. Адреса в разделе «Ещё».",
                    Modifier.fillMaxWidth().statusBarsPadding().padding(12.dp), color = MaterialTheme.colorScheme.error)
            }
        },
        bottomBar = {
            if (openEffect < 0) {
                val cs = MaterialTheme.colorScheme
                NavigationBar(containerColor = cs.surface, tonalElevation = 0.dp) {
                    Tab.values().forEachIndexed { index, t ->
                        NavigationBarItem(
                            selected = tab == index,
                            onClick = {
                                if (tab == Tab.DRAW.ordinal && index != Tab.DRAW.ordinal) vm.exitDrawing()
                                tab = index
                            },
                            icon = { Icon(t.icon, contentDescription = t.title) },
                            label = { Text(t.title, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = cs.onPrimaryContainer,
                                selectedTextColor = cs.onSurface,
                                indicatorColor = cs.primaryContainer,
                                unselectedIconColor = cs.onSurfaceVariant,
                                unselectedTextColor = cs.onSurfaceVariant,
                            ),
                        )
                    }
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            val effectId = openEffect
            if (effectId >= 0) {
                EffectDetailScreen(vm, effectId, onBack = { openEffect = -1 }, onOpenEffect = open)
            } else when (Tab.values()[tab]) {
                Tab.HOME -> HomeScreen(
                    vm,
                    onOpenEffect = open,
                    onGoEffects = { tab = Tab.EFFECTS.ordinal },
                    onGoMore = { tab = Tab.MORE.ordinal },
                )
                Tab.EFFECTS -> EffectsScreen(vm, onOpenEffect = open)
                Tab.DRAW -> DrawScreen(vm, foreground)
                Tab.MORE -> MoreScreen(vm)
            }
        }
    }
}
