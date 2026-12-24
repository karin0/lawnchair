package app.lawnchair.gestures.ui

import android.content.Context
import android.content.pm.ShortcutInfo
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import android.os.Process
import androidx.annotation.UiThread
import androidx.appcompat.content.res.AppCompatResources
import app.lawnchair.gestures.config.GestureHandlerConfig
import app.lawnchair.gestures.config.GestureHandlerOption
import app.lawnchair.gestures.config.gestureHandlerOptions
import com.android.launcher3.LauncherAppState
import com.android.launcher3.icons.mono.ThemedIconDrawable
import com.android.launcher3.model.ShortcutsChangedTask
import com.android.launcher3.util.Executors

/**
 * Draws a shortcut to a gesture action of this launcher in the current theme colors. The system
 * keeps only the bitmap from when the shortcut was created.
 */
object GestureShortcutIcon {

    // Leaves the glyph a third of the visible icon, as wide as those of themed icons.
    private const val GLYPH_INSET = 0.32f

    private val actions: Map<String, GestureHandlerConfig> = gestureHandlerOptions
        .filterIsInstance<GestureHandlerOption.Simple>()
        .associate { LawnchairShortcutActivity.shortcutIdOf(it.obj) to it.obj }

    private var refreshedColors: IntArray? = null

    private fun actionOf(context: Context, shortcut: ShortcutInfo) = if (shortcut.`package` == context.packageName) actions[shortcut.id] else null

    @JvmStatic
    fun isAvailable(context: Context, shortcut: ShortcutInfo) = actionOf(context, shortcut) != null

    @JvmStatic
    fun load(context: Context, shortcut: ShortcutInfo): Drawable? {
        val action = actionOf(context, shortcut) ?: return null
        val (background, foreground) = ThemedIconDrawable.COLORS_LOADER(context)
        val glyph = AppCompatResources.getDrawable(context, action.iconRes)!!.mutate().apply { setTint(foreground) }
        return AdaptiveIconDrawable(ColorDrawable(background), InsetDrawable(glyph, GLYPH_INSET))
    }

    /**
     * Draws the shortcuts on the home screen again if the theme colors changed since the last call.
     * The model ignores the task before it has loaded, and then draws them in the current colors.
     */
    @UiThread
    fun refresh(context: Context) {
        val colors = ThemedIconDrawable.COLORS_LOADER(context)
        if (colors.contentEquals(refreshedColors)) return
        refreshedColors = colors
        Executors.MODEL_EXECUTOR.execute {
            LauncherAppState.getInstance(context).model.enqueueModelUpdateTask(
                ShortcutsChangedTask(context.packageName, emptyList(), Process.myUserHandle(), false),
            )
        }
    }
}
