package app.lawnchair.search.algorithms.engine.provider.apps

import android.content.Context
import app.lawnchair.preferences2.PreferenceManager2
import app.lawnchair.preferences2.firstCached
import app.lawnchair.search.algorithms.engine.LabelSearch
import app.lawnchair.search.algorithms.engine.SearchResult
import app.lawnchair.search.algorithms.filterHiddenApps
import com.android.launcher3.model.AllAppsList
import com.android.launcher3.model.data.AppInfo
import java.text.Normalizer
import java.util.Locale

object AppSearchProvider {

    private val DIACRITICS_REMOVE_PATTERN = "\\p{M}+".toRegex()

    fun visibleApps(context: Context, query: String, allApps: AllAppsList): List<AppInfo> {
        val prefs = PreferenceManager2.getInstance(context)
        return allApps.data.asSequence()
            .filterHiddenApps(normalize(query), prefs.hiddenApps.firstCached(), prefs.hiddenAppsInSearch.firstCached())
            .toList()
    }

    fun search(context: Context, query: String, visibleApps: List<AppInfo>): List<SearchResult.App> {
        val prefs = PreferenceManager2.getInstance(context)
        val maxAppResults = prefs.maxAppSearchResultCount.firstCached()
        val enableFuzzySearch = prefs.enableFuzzySearch.firstCached()

        val matches = LabelSearch.INSTANCE.get(context).searchApps(query, visibleApps).ifEmpty {
            if (enableFuzzySearch) fuzzySearch(visibleApps, normalize(query), maxAppResults) else emptyList()
        }

        return matches.take(maxAppResults).map { SearchResult.App(data = it) }
    }

    private fun fuzzySearch(apps: List<AppInfo>, query: String, maxResultsCount: Int): List<AppInfo> {
        return apps
            .mapNotNull { app ->
                val matchResult = AppMatcher.match(stripDiacritics(app.title.toString()), query)
                if (matchResult.type == MatchType.NO_MATCH) null else Pair(app, matchResult)
            }
            .sortedWith(
                compareBy(
                    { it.second.type.priority },
                    { -it.second.score },
                ),
            )
            .map { it.first }
            .take(maxResultsCount)
    }

    private fun normalize(query: String): String = stripDiacritics(query).lowercase(Locale.getDefault())

    private fun stripDiacritics(input: String): String {
        return Normalizer.normalize(input, Normalizer.Form.NFKD)
            .replace(DIACRITICS_REMOVE_PATTERN, "")
    }
}
