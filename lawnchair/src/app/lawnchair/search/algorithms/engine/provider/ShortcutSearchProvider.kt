package app.lawnchair.search.algorithms.engine.provider

import android.content.Context
import android.content.pm.ShortcutInfo
import app.lawnchair.search.algorithms.engine.LabelSearch
import app.lawnchair.search.algorithms.engine.SearchResult
import app.lawnchair.util.isDefaultLauncher
import com.android.launcher3.model.data.AppInfo
import com.android.launcher3.popup.PopupPopulator
import com.android.launcher3.shortcuts.ShortcutRequest
import com.android.launcher3.util.ComponentKey

object ShortcutSearchProvider {
    private const val MAX_MATCHES = 5

    /**
     * Returns the shortcuts of the only app in [appResults], followed by the shortcuts of [apps] that
     * match [query] by their own labels.
     */
    fun search(context: Context, query: String, apps: List<AppInfo>, appResults: List<SearchResult.App>): List<SearchResult.Shortcut> {
        val shortcuts = getShortcuts(context, apps)
        val singleApp = appResults.singleOrNull()?.data
        val ofSingleApp = shortcuts
            .filter { singleApp != null && it.activity == singleApp.targetComponent && it.userHandle == singleApp.user }
            .let { PopupPopulator.sortAndFilterShortcuts(it.toMutableList()) }
        val matches = LabelSearch.INSTANCE.get(context).searchShortcuts(query, shortcuts - ofSingleApp.toSet()).take(MAX_MATCHES)
        return (ofSingleApp + matches).map { SearchResult.Shortcut(data = it) }
    }

    /** Returns the shortcuts that [apps] publish, which only the default launcher can read. */
    fun getShortcuts(context: Context, apps: List<AppInfo>): List<ShortcutInfo> {
        if (!context.isDefaultLauncher()) return emptyList()
        val activities = apps.mapTo(HashSet()) { it.toComponentKey() }
        return apps.map { it.user }.distinct()
            .flatMap { ShortcutRequest(context, it).query(ShortcutRequest.PUBLISHED) }
            .filter { it.isEnabled && ComponentKey(it.activity, it.userHandle) in activities }
    }
}
