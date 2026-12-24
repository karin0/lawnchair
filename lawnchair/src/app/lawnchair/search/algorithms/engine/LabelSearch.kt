package app.lawnchair.search.algorithms.engine

import android.content.Context
import android.content.pm.ShortcutInfo
import app.lawnchair.labelsearch.Label
import app.lawnchair.labelsearch.LabelIndex
import app.lawnchair.search.algorithms.data.SettingInfo
import app.lawnchair.search.algorithms.engine.provider.SettingsPages
import app.lawnchair.search.algorithms.engine.provider.ShortcutSearchProvider
import com.android.launcher3.model.data.AppInfo
import com.android.launcher3.util.MainThreadInitializedObject
import com.android.launcher3.util.SafeCloseable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Finds apps, shortcuts and settings pages by the labels that they show on the screen. */
class LabelSearch private constructor(private val context: Context) : SafeCloseable {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutableRevision = MutableStateFlow(0)
    private val index = LabelIndex(
        executor = Dispatchers.IO.limitedParallelism(1).asExecutor(),
        openDictionary = { context.assets.open("ipadic/$it") },
        onNamesRead = { mutableRevision.update { it + 1 } },
    )
    private val settingsPages = SettingsPages(context)
    private var warmUp: Job? = null

    /** Changes when names become searchable by their Japanese readings, so that a search can rerun. */
    val revision: StateFlow<Int> = mutableRevision.asStateFlow()

    /** Indexes the labels in the background, so that the first search after a change finds them all. */
    fun prepare(apps: List<AppInfo>) {
        warmUp?.cancel()
        warmUp = scope.launch {
            index.prepare(
                apps.map(::nameOf) +
                    ShortcutSearchProvider.getShortcuts(context, apps).map(::nameOf) +
                    settingsPages.get().map { it.name },
            )
        }
    }

    fun searchApps(query: String, apps: List<AppInfo>): List<AppInfo> = index.search(query, apps) { Label(nameOf(it), it.targetPackage.orEmpty()) }

    fun searchShortcuts(query: String, shortcuts: List<ShortcutInfo>): List<ShortcutInfo> = index.search(query, shortcuts) { Label(nameOf(it)) }

    fun searchSettings(query: String): List<SettingInfo> = index.search(query, settingsPages.get()) { Label(it.name, it.topic) }

    override fun close() = scope.cancel()

    private fun nameOf(app: AppInfo) = app.title?.toString().orEmpty()

    private fun nameOf(shortcut: ShortcutInfo) = shortcut.shortLabel?.toString().orEmpty()

    companion object {
        @JvmField
        val INSTANCE = MainThreadInitializedObject(::LabelSearch)
    }
}
