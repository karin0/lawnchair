package app.lawnchair.search.algorithms.engine.provider

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.LocaleList
import android.provider.Settings
import app.lawnchair.search.algorithms.data.SettingInfo
import java.lang.reflect.Modifier

/**
 * The settings pages that an app may open, under the titles that they show in the current language.
 * A page without a title of its own is named after its action.
 */
class SettingsPages(private val context: Context) {

    @Volatile
    private var cached: Pair<LocaleList, List<SettingInfo>>? = null

    fun get(): List<SettingInfo> {
        val locales = context.resources.configuration.locales
        cached?.let { (cachedLocales, pages) -> if (cachedLocales == locales) return pages }
        return load().also { cached = locales to it }
    }

    // Several actions can open the same page, which stays searchable by the topic of each.
    private fun load(): List<SettingInfo> = declaredActions()
        .mapNotNull { (constant, action) -> resolve(constant, action) }
        .sortedByDescending { it.action == Settings.ACTION_SETTINGS }
        .groupBy { it.name }
        .map { (_, pages) -> pages.first().copy(topic = pages.joinToString(" ") { it.topic }) }

    private fun declaredActions(): List<Pair<String, String>> = Settings::class.java.fields
        .filter { it.type == String::class.java && Modifier.isStatic(it.modifiers) && it.name.startsWith("ACTION_") }
        .filter { field -> TARGETED_PAGES.none { it in field.name } }
        .map { it.name to it.get(null) as String }

    private fun resolve(constant: String, action: String): SettingInfo? {
        val packageManager = context.packageManager
        val activity = packageManager.resolveActivity(Intent(action), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo ?: return null
        val permission = activity.permission
        val allowed = permission == null || context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
        if (!activity.exported || !allowed) return null
        val topic = constant.removePrefix("ACTION_").removeSuffix("_SETTINGS").replace('_', ' ').lowercase()
        val titled = action == Settings.ACTION_SETTINGS || activity.labelRes != 0 || activity.nonLocalizedLabel != null
        return SettingInfo(
            name = if (titled) activity.loadLabel(packageManager).toString() else topic.replaceFirstChar(Char::uppercase),
            topic = topic,
            action = action,
        )
    }

    private companion object {
        // These need an argument from the caller, such as the package to show.
        val TARGETED_PAGES = listOf("REQUEST", "PERMISSION", "DETAIL", "REMOTE")
    }
}
