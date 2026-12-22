package com.bibletounlock.app.lock

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.FrameLayout
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.annotation.MainThread
import androidx.annotation.RequiresApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.bibletounlock.app.R
import com.bibletounlock.app.domain.Settings
import com.bibletounlock.app.ui.theme.AppTheme

/** The one full-screen window over a locked app. Main thread only, so it is added and removed exactly once. */
@MainThread
class ShieldOverlay(
    private val context: Context,
    private val actions: Actions,
    private val onCannotShow: () -> Unit,
) {
    interface Actions {
        fun read()
        fun peek()
        fun continueUse()
        fun goHome()
    }

    private class Attached(val root: View, val owner: OverlayOwner)

    private val windows = context.getSystemService(WindowManager::class.java)
    private var attached: Attached? = null
    private var shown by mutableStateOf<ShieldState.Visible?>(null)
    private var settings by mutableStateOf(Settings())

    fun render(state: ShieldState, settings: Settings) {
        this.settings = settings
        when (state) {
            ShieldState.Hidden -> hide()
            is ShieldState.Visible -> {
                shown = state
                if (attached == null) show()
            }
        }
    }

    fun hide() {
        val current = attached ?: return
        attached = null
        current.owner.destroy()
        try {
            windows.removeViewImmediate(current.root)
        } catch (_: IllegalArgumentException) {
            // The system already removed the window, for example because the permission was revoked.
        }
        shown = null
    }

    private fun show() {
        val owner = OverlayOwner()
        val root = OverlayRoot(context) { actions.goHome() }
        root.setViewTreeLifecycleOwner(owner)
        root.setViewTreeViewModelStoreOwner(owner)
        root.setViewTreeSavedStateRegistryOwner(owner)
        root.addView(ComposeView(context).apply { setContent { Content(root) } })
        try {
            windows.addView(root, layoutParams())
        } catch (_: WindowManager.BadTokenException) {
            owner.destroy()
            onCannotShow()
            return
        } catch (_: SecurityException) {
            owner.destroy()
            onCannotShow()
            return
        }
        owner.resume()
        attached = Attached(root, owner)
    }

    @androidx.compose.runtime.Composable
    private fun Content(root: View) {
        AppTheme(settings.themeMode, settings.dynamicColor) {
            val lightBackground = MaterialTheme.colorScheme.primaryContainer.luminance() > 0.5f
            SideEffect { if (Build.VERSION.SDK_INT >= 30) setBarIcons(root, lightBackground) }
            shown?.let { ShieldScreen(it, actions) }
        }
    }

    @RequiresApi(30)
    private fun setBarIcons(root: View, lightBackground: Boolean) {
        val bars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        root.windowInsetsController?.setSystemBarsAppearance(if (lightBackground) bars else 0, bars)
    }

    private fun layoutParams() = LayoutParams(
        LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT,
        LayoutParams.TYPE_APPLICATION_OVERLAY,
        LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_INSET_DECOR or
            LayoutParams.FLAG_HARDWARE_ACCELERATED or LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS,
        PixelFormat.OPAQUE,
    ).apply {
        title = context.getString(R.string.lock_window_title)
        if (Build.VERSION.SDK_INT >= 30) {
            fitInsetsTypes = 0
            layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else if (Build.VERSION.SDK_INT >= 28) {
            layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }
}

/** Back leads home, never to a dead end. Apps targeting Android 16 get a callback there instead of a key event. */
private class OverlayRoot(context: Context, private val onBack: () -> Unit) : FrameLayout(context) {
    private var backCallback: Any? = null

    init {
        if (Build.VERSION.SDK_INT < 30) {
            @Suppress("DEPRECATION")
            systemUiVisibility = SYSTEM_UI_FLAG_LAYOUT_STABLE or SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) onBack()
        return true
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (Build.VERSION.SDK_INT >= 33) {
            val callback = OnBackInvokedCallback(onBack)
            findOnBackInvokedDispatcher()
                ?.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback)
            backCallback = callback
        }
    }

    override fun onDetachedFromWindow() {
        if (Build.VERSION.SDK_INT >= 33) {
            (backCallback as? OnBackInvokedCallback)?.let {
                findOnBackInvokedDispatcher()?.unregisterOnBackInvokedCallback(it)
            }
        }
        super.onDetachedFromWindow()
    }
}

/** The owners an Activity would normally provide to Compose. */
private class OverlayOwner : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = registry
    override val viewModelStore = ViewModelStore()
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

    init {
        savedState.performRestore(null)
        registry.currentState = Lifecycle.State.CREATED
    }

    fun resume() {
        registry.currentState = Lifecycle.State.RESUMED
    }

    fun destroy() {
        registry.currentState = Lifecycle.State.DESTROYED
        viewModelStore.clear()
    }
}
