package com.acooldog.toolbox.ui

import android.content.Context
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.*
import androidx.savedstate.*
import com.acooldog.toolbox.R
import com.acooldog.toolbox.ui.theme.PaodouTheme
import ui.feice.mochi.basic.*
import ui.feice.mochi.icons.MochiIonicon
import ui.feice.mochi.list.MochiListCard
import ui.feice.mochi.theme.MochiTheme

/** The application overlay remains interactive while its activity is stopped. */
class FloatingRouteWindow(
    context: Context, map: View, drag: View.OnTouchListener, resize: View.OnTouchListener,
    pause: Runnable, resume: Runnable,
) : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
    override val lifecycle = LifecycleRegistry(this)
    override val viewModelStore = ViewModelStore()
    private val controller = SavedStateRegistryController.create(this)
    override val savedStateRegistry get() = controller.savedStateRegistry
    var title by mutableStateOf("")
    var running by mutableStateOf(false)
    var masked by mutableStateOf(false)
    var resumable by mutableStateOf(false)
    var buttonSize by mutableIntStateOf(44)
    val root = ComposeView(context)

    init {
        controller.performRestore(null)
        lifecycle.currentState = Lifecycle.State.CREATED
        root.setViewTreeLifecycleOwner(this)
        root.setViewTreeSavedStateRegistryOwner(this)
        root.setViewTreeViewModelStoreOwner(this)
        root.setContent {
            PaodouTheme {
                FloatingCard(title, buttonSize, running, running || resumable, drag, resize,
                    toggle = { if (running) pause.run() else resume.run() }) {
                    AndroidView(factory = { map }, modifier = Modifier.fillMaxSize(),
                        onRelease = { (it.parent as? android.view.ViewGroup)?.removeView(it) })
                    if (masked) {
                        Box(Modifier.fillMaxSize().background(MochiTheme.colorScheme.surface)
                            .clickable { map.performClick() }, contentAlignment = Alignment.Center) {
                            MochiIonicon("lock-closed", contentDescription = stringResource(R.string.route_privacy_overlay_message))
                        }
                    }
                }
            }
        }
    }

    fun setVisible(visible: Boolean) {
        lifecycle.currentState = if (visible) Lifecycle.State.RESUMED else Lifecycle.State.CREATED
    }

    fun destroy() {
        root.disposeComposition()
        lifecycle.currentState = Lifecycle.State.DESTROYED
        viewModelStore.clear()
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun FloatingCard(
    title: String, buttonSize: Int, running: Boolean = true, enabled: Boolean = true,
    drag: View.OnTouchListener? = null, resize: View.OnTouchListener? = null,
    toggle: () -> Unit = {}, map: @Composable () -> Unit,
) {
    val colors = MochiTheme.colorScheme
    val view = LocalView.current
    MochiListCard(Modifier.fillMaxSize(), animateHeight = false) {
        Column(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
            Row(Modifier.fillMaxWidth().height(38.dp).pointerInteropFilter { drag?.onTouch(view, it) == true },
                verticalAlignment = Alignment.CenterVertically) {
                MochiIonicon("reorder-two", contentDescription = stringResource(R.string.overlay_drag), tint = colors.primary)
                Text(title, style = MochiTheme.textStyles.footnote, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 4.dp))
            }
            Box(Modifier.weight(1f).fillMaxWidth().background(colors.surfaceContainerHigh), contentAlignment = Alignment.Center) { map() }
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                MochiButton(onClick = toggle, enabled = enabled, style = MochiButtonStyle.Filled,
                    modifier = Modifier.weight(1f), minHeight = buttonSize.dp, contentPadding = PaddingValues(2.dp)) {
                    MochiIonicon(if (running) "pause" else "play", size = 18.dp,
                        contentDescription = stringResource(if (running) R.string.route_floating_window_pause else R.string.route_floating_window_resume))
                }
                Box(Modifier.size(38.dp).pointerInteropFilter { resize?.onTouch(view, it) == true }, contentAlignment = Alignment.Center) {
                    MochiIonicon("resize", contentDescription = stringResource(R.string.overlay_resize), tint = colors.onSurfaceVariant)
                }
            }
        }
    }
}
