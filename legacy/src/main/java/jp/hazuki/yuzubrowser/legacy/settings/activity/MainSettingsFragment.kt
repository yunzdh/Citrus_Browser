/*
 * Copyright (C) 2017-2020 Hazuki
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package jp.hazuki.yuzubrowser.legacy.settings.activity

import android.app.Activity
import android.app.role.RoleManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.preference.Preference
import jp.hazuki.yuzubrowser.legacy.Constants
import jp.hazuki.yuzubrowser.legacy.R
import jp.hazuki.yuzubrowser.legacy.help.BROWSER_HELP_URL
import jp.hazuki.yuzubrowser.core.utility.log.Logger
import jp.hazuki.yuzubrowser.ui.extensions.registerForStartActivityForResult

class MainSettingsFragment : YuzuPreferenceFragment() {

    private var roleRequestTime = 0L

    // createRequestRoleIntent 必须用 startActivityForResult 方式启动，
    // 否则系统的 RequestRoleActivity 拿不到调用方，会直接 finish，表现为“点了没反应”
    private val roleLauncher = registerForStartActivityForResult {
        updateDefaultBrowserSummary()
        val activity = activity ?: return@registerForStartActivityForResult
        // 系统弹窗被抑制（多次拒绝/部分 ROM）时会瞬间返回，这时改走系统设置页
        val tooFast = SystemClock.elapsedRealtime() - roleRequestTime < 500
        if (tooFast && !isDefaultBrowser(activity)) {
            openFallbackSettings(activity)
        }
    }

    override fun onResume() {
        super.onResume()
        updateDefaultBrowserSummary()
    }

    private fun updateDefaultBrowserSummary() {
        val pref = findPreference<Preference>("default_browser") ?: return
        val activity = activity ?: return
        pref.summary = if (isDefaultBrowser(activity)) getString(R.string.pref_default_browser_summary_yes)
        else getString(R.string.pref_default_browser_summary_no)
    }

    override fun onCreateYuzuPreferences(savedInstanceState: Bundle?, rootKey: String?) {
        addPreferencesFromResource(R.xml.pref_main)

        findPreference<Preference>("fragment_browser")!!.setOnPreferenceClickListener {
            openFragment(BrowserSettingsFragment())
            true
        }
        findPreference<Preference>("fragment_page")!!.setOnPreferenceClickListener {
            openFragment(PageSettingFragment())
            true
        }
        findPreference<Preference>("fragment_privacy")!!.setOnPreferenceClickListener {
            openFragment(PrivacyFragment())
            true
        }
        findPreference<Preference>("fragment_ui")!!.setOnPreferenceClickListener {
            openFragment(UiSettingFragment())
            true
        }
        findPreference<Preference>("fragment_action")!!.setOnPreferenceClickListener {
            openFragment(ActionSettingsFragment())
            true
        }
        findPreference<Preference>("fragment_custom")!!.setOnPreferenceClickListener {
            parentFragmentManager.beginTransaction()
                .replace(R.id.container, HomeCustomFragment())
                .addToBackStack("fragment_custom")
                .commit()
            true
        }
        findPreference<Preference>("fragment_speseddial")!!.setOnPreferenceClickListener {
            openFragment(SpeeddialFragment())
            true
        }
        findPreference<Preference>("fragment_application")!!.setOnPreferenceClickListener {
            openFragment(ApplicationSettingsFragment())
            true
        }
        findPreference<Preference>("fragment_import_export")!!.setOnPreferenceClickListener {
            openFragment(ImportExportFragment())
            true
        }
        findPreference<Preference>("default_browser")!!.let { pref ->
            updateDefaultBrowserSummary()
            pref.setOnPreferenceClickListener {
                val activity = activity ?: return@setOnPreferenceClickListener true
                openDefaultBrowserSettings(activity)
                true
            }
        }
        findPreference<Preference>("activity_help")!!.setOnPreferenceClickListener {
            val activity = activity ?: return@setOnPreferenceClickListener true
            val intent = Intent(Constants.intent.ACTION_OPEN_DEFAULT)
            intent.setClassName(activity, Constants.activity.MAIN_BROWSER)
            intent.data = Uri.parse(BROWSER_HELP_URL)
            startActivity(intent)
            true
        }
        findPreference<Preference>("fragment_about")!!.setOnPreferenceClickListener {
            openFragment(AboutFragment())
            true
        }
    }

    private fun isDefaultBrowser(activity: Activity): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = activity.getSystemService(RoleManager::class.java) ?: return false
            return roleManager.isRoleAvailable(RoleManager.ROLE_BROWSER) &&
                    roleManager.isRoleHeld(RoleManager.ROLE_BROWSER)
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("http://www.example.com"))
        val resolved = activity.packageManager.resolveActivity(intent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
        return resolved?.activityInfo?.packageName == activity.packageName
    }

    private fun openDefaultBrowserSettings(activity: Activity) {
        // Android 10+ 优先走角色请求，系统会直接弹出“设为默认浏览器”对话框
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !isDefaultBrowser(activity)) {
            try {
                val roleManager = activity.getSystemService(RoleManager::class.java)
                if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_BROWSER)) {
                    roleRequestTime = SystemClock.elapsedRealtime()
                    roleLauncher.launch(roleManager.createRequestRoleIntent(RoleManager.ROLE_BROWSER))
                    return
                }
            } catch (e: Exception) {
                Logger.w(TAG, "role request unavailable", e)
            }
        }
        openFallbackSettings(activity)
    }

    private fun openFallbackSettings(activity: Activity) {
        val candidates = ArrayList<Pair<String, Intent>>()

        // 系统默认应用设置页
        candidates.add("default_apps" to Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))

        // 应用详情页（大部分 ROM 都有，里面能改默认打开方式）
        candidates.add("app_details" to Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + activity.packageName)
        ))

        // 系统设置首页兜底
        candidates.add("settings" to Intent(Settings.ACTION_SETTINGS))

        // 注意：targetSdk 30 有包可见性限制，resolveActivity 对系统设置页常返回 null，
        // 所以这里不预先检查，直接 startActivity 并捕获异常
        val tried = ArrayList<String>()
        for ((name, intent) in candidates) {
            try {
                activity.startActivity(intent)
                return
            } catch (e: Exception) {
                tried.add(name + ": " + e.javaClass.simpleName)
            }
        }

        Logger.w(TAG, "open default browser settings failed: " + tried.joinToString(", "))
        try {
            AlertDialog.Builder(activity)
                .setTitle(R.string.pref_default_browser)
                .setMessage(getString(R.string.pref_default_browser_manual_hint))
                .setPositiveButton(android.R.string.ok, null)
                .show()
        } catch (e: Exception) {
            Toast.makeText(activity, R.string.pref_default_browser_manual_hint, Toast.LENGTH_LONG).show()
        }
    }

    private companion object {
        private const val TAG = "MainSettingsFragment"
    }

}
