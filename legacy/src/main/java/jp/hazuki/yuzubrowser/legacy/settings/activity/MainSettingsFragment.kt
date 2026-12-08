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
import android.provider.Settings
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.preference.Preference
import jp.hazuki.yuzubrowser.legacy.Constants
import jp.hazuki.yuzubrowser.legacy.R
import jp.hazuki.yuzubrowser.legacy.help.BROWSER_HELP_URL
import jp.hazuki.yuzubrowser.core.utility.log.Logger

class MainSettingsFragment : YuzuPreferenceFragment() {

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
            pref.summary = activity?.let {
                if (isDefaultBrowser(it)) getString(R.string.pref_default_browser_summary_yes)
                else getString(R.string.pref_default_browser_summary_no)
            }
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
        return false
    }

    private fun openDefaultBrowserSettings(activity: Activity) {
        val candidates = ArrayList<Pair<String, Intent>>()

        // Android 10+ 优先走角色请求，系统会直接弹出“设为默认浏览器/默认应用”
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val roleManager = activity.getSystemService(RoleManager::class.java)
                if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_BROWSER)) {
                    candidates.add("role" to roleManager.createRequestRoleIntent(RoleManager.ROLE_BROWSER))
                }
            } catch (e: Exception) {
                Logger.w(TAG, "role request unavailable", e)
            }
        }

        // 系统默认应用设置页
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            candidates.add("default_apps" to Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
        }

        // 应用详情页（大部分 ROM 都有，里面能改默认打开方式）
        candidates.add("app_details" to Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + activity.packageName)
        ))

        // 系统设置首页兜底
        candidates.add("settings" to Intent(Settings.ACTION_SETTINGS))

        val tried = ArrayList<String>()
        for ((name, intent) in candidates) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                val resolved = activity.packageManager.resolveActivity(intent, 0)
                if (resolved == null) {
                    tried.add(name + ": 无可用界面")
                    continue
                }
                activity.startActivity(intent)
                return
            } catch (e: Exception) {
                tried.add(name + ": " + (e.javaClass.simpleName ?: "Exception"))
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
