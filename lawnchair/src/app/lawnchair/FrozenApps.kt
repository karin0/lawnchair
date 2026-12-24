package app.lawnchair

import android.Manifest.permission.CHANGE_COMPONENT_ENABLED_STATE
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.IncrementalStatesInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherActivityInfoInternal
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Path
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Process
import android.os.UserHandle
import android.util.Log
import android.widget.Toast
import com.android.launcher3.R
import com.android.launcher3.icons.UserBadgeDrawable
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.ItemInfoWithIcon
import com.android.launcher3.util.ComponentKey

/**
 * Apps of the current user that are disabled as a whole. The launcher shows them beside the enabled
 * apps and enables one when it is opened.
 *
 * [LauncherApps] hides disabled apps, so its lookups are replaced by the ones here wherever a frozen
 * app has to be found. They do not depend on the permission to enable apps, since a launcher that
 * loses it for a while would otherwise delete the home screen icons of these apps for good.
 */
object FrozenApps {

    private const val TAG = "FrozenApps"

    /**
     * Builds a real [LauncherActivityInfo] with the hidden constructors of Android 16 and 17. It is
     * null on a release that changed them. Frozen apps are then left out of the drawer and search, and
     * [isInstalled] keeps their home screen icons.
     */
    private val newLauncherActivityInfo: ((Context, ActivityInfo) -> LauncherActivityInfo)? by lazy {
        runCatching {
            val newInternal = LauncherActivityInfoInternal::class.java.getDeclaredConstructor(
                ActivityInfo::class.java,
                IncrementalStatesInfo::class.java,
                UserHandle::class.java,
                Boolean::class.java,
            )
            val newInfo = LauncherActivityInfo::class.java
                .getDeclaredConstructor(Context::class.java, LauncherActivityInfoInternal::class.java)
                .apply { isAccessible = true }
            val installed = IncrementalStatesInfo(false, 1f, 0);
            { context: Context, activity: ActivityInfo ->
                newInfo.newInstance(context, newInternal.newInstance(activity, installed, Process.myUserHandle(), false))
            }
        }.onFailure { Log.e(TAG, "Unknown LauncherActivityInfo constructors, frozen apps are not listed", it) }.getOrNull()
    }

    @JvmStatic
    fun getActivityList(context: Context, packageName: String?, user: UserHandle): List<LauncherActivityInfo> {
        val enabled = context.getSystemService(LauncherApps::class.java).getActivityList(packageName, user)
        val create = newLauncherActivityInfo.takeIf { isSupported(user) } ?: return enabled
        val known = enabled.mapTo(HashSet()) { it.componentName }
        return enabled + queryActivities(context, packageName, known).map { create(context, it) }
    }

    @JvmStatic
    fun resolveActivity(context: Context, intent: Intent, user: UserHandle): LauncherActivityInfo? {
        context.getSystemService(LauncherApps::class.java).resolveActivity(intent, user)?.let { return it }
        val component = intent.component ?: return null
        val create = newLauncherActivityInfo.takeIf { isSupported(user) } ?: return null
        return queryActivities(context, component.packageName)
            .firstOrNull { it.componentName == component }
            ?.let { create(context, it) }
    }

    @JvmStatic
    fun isActivityEnabled(context: Context, component: ComponentName, user: UserHandle): Boolean = context.getSystemService(LauncherApps::class.java).isActivityEnabled(component, user) ||
        (isSupported(user) && queryActivities(context, component.packageName).any { it.componentName == component })

    /** Whether the app has an activity to launch, no matter if the app is frozen. */
    @JvmStatic
    fun isInstalled(context: Context, packageName: String, user: UserHandle): Boolean = isSupported(user) && queryActivities(context, packageName).isNotEmpty()

    fun isFrozen(info: ApplicationInfo): Boolean = !info.enabled && isSupported(UserHandle.getUserHandleForUid(info.uid))

    /**
     * Whether the drawer and search list the app. A disabled system app was usually turned off by the
     * ROM or to get rid of it, so it only keeps the icons that the user placed on the home screen.
     */
    @JvmStatic
    fun isListed(info: LauncherActivityInfo): Boolean = info.applicationInfo.enabled || info.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM == 0

    /**
     * Enables the app of [item] if it is frozen, so that it can be started right afterwards. Returns
     * false after telling the user why when it cannot be enabled.
     */
    @JvmStatic
    fun unfreeze(context: Context, item: ItemInfo?): Boolean {
        if (item !is ItemInfoWithIcon || !item.isFrozen) return true
        return enable(context, item.targetPackage ?: return true)
    }

    /** Does the same as the other overload for the app of [key]. */
    fun unfreeze(context: Context, key: ComponentKey): Boolean {
        val packageName = key.componentName.packageName
        val isFrozen = isSupported(key.user) &&
            queryActivities(context, packageName).any { !it.applicationInfo.enabled }
        return !isFrozen || enable(context, packageName)
    }

    private fun enable(context: Context, packageName: String): Boolean {
        if (context.checkSelfPermission(CHANGE_COMPONENT_ENABLED_STATE) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(context, R.string.frozen_app_no_permission, Toast.LENGTH_LONG).show()
            return false
        }
        return try {
            context.packageManager.setApplicationEnabledSetting(
                packageName,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                0,
            )
            true
        } catch (e: IllegalArgumentException) {
            // The app was uninstalled, and the launcher has yet to remove its icon.
            Log.w(TAG, "Unable to enable $packageName", e)
            Toast.makeText(context, R.string.activity_not_found, Toast.LENGTH_SHORT).show()
            false
        }
    }

    @JvmStatic
    fun newBadge(context: Context, isThemed: Boolean, shape: Path?): Drawable = UserBadgeDrawable(context, R.drawable.ic_frozen_app_badge, R.color.badge_tint_frozen, isThemed, shape)

    private fun isSupported(user: UserHandle) = Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA && user == Process.myUserHandle()

    /**
     * The launcher activities of enabled and frozen apps, except [known]. A caller that asked
     * [LauncherApps] before must accept both, since an app that changes its state between the two
     * lookups would otherwise look uninstalled and lose its home screen icons.
     */
    private fun queryActivities(
        context: Context,
        packageName: String?,
        known: Set<ComponentName> = emptySet(),
    ): List<ActivityInfo> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(packageName)
        return context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DISABLED_COMPONENTS)
            .map { it.activityInfo }
            .filter { it.componentName !in known && isSelfEnabled(context, it) }
    }

    /** Whether the activity is enabled once its app is, unlike an alternative icon that is not in use. */
    private fun isSelfEnabled(context: Context, activity: ActivityInfo): Boolean {
        val setting = try {
            context.packageManager.getComponentEnabledSetting(activity.componentName)
        } catch (_: IllegalArgumentException) {
            // The app was uninstalled after the query.
            return false
        }
        return when (setting) {
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> activity.enabled
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            else -> false
        }
    }
}
