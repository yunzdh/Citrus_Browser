/*
 * Copyright (C) 2017 Hazuki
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
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.commit
import androidx.fragment.app.setFragmentResultListener
import androidx.preference.Preference
import jp.hazuki.yuzubrowser.core.utility.utils.ui
import jp.hazuki.yuzubrowser.legacy.R
import jp.hazuki.yuzubrowser.legacy.settings.preference.ThemePreference
import jp.hazuki.yuzubrowser.legacy.speeddial.HomeBackground
import jp.hazuki.yuzubrowser.ui.RestartActivity
import jp.hazuki.yuzubrowser.ui.extensions.registerForStartActivityForResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

class UiSettingFragment : YuzuPreferenceFragment() {

    private val backgroundLauncher = registerForStartActivityForResult { result ->
        if (result.resultCode != Activity.RESULT_OK) return@registerForStartActivityForResult
        val uri = result.data?.data ?: return@registerForStartActivityForResult
        val context = requireContext().applicationContext
        ui {
            val saved = withContext(Dispatchers.IO) { HomeBackground.save(context, uri) }
            Toast.makeText(
                context,
                if (saved) R.string.pref_home_background_saved
                else R.string.pref_home_background_failed,
                Toast.LENGTH_SHORT
            ).show()
            updateBackgroundSummary()
        }
    }

    private fun updateBackgroundSummary() {
        val pref = findPreference<Preference>("home_background") ?: return
        pref.summary = getString(
            if (HomeBackground.exists(requireContext())) R.string.pref_home_background_custom
            else R.string.pref_home_background_default
        )
    }

    override fun onCreateYuzuPreferences(savedInstanceState: Bundle?, rootKey: String?) {
        addPreferencesFromResource(R.xml.pref_ui_settings)
        findPreference<Preference>("theme_setting")!!.setOnPreferenceChangeListener { _, _ ->
            ui {
                delay(100L)
                startActivity(RestartActivity.createIntent(requireContext()))
            }
            true
        }

        findPreference<Preference>("theme_management")!!.setOnPreferenceClickListener {
            openFragment(ThemeManagementFragment())
            true
        }

        updateBackgroundSummary()
        findPreference<Preference>("home_background")!!.setOnPreferenceClickListener {
            AlertDialog.Builder(requireContext())
                .setTitle(R.string.pref_home_background)
                .setItems(
                    arrayOf(
                        getString(R.string.pref_home_background_choose),
                        getString(R.string.pref_home_background_reset)
                    )
                ) { _, which ->
                    if (which == 0) {
                        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                            type = "image/*"
                            addCategory(Intent.CATEGORY_OPENABLE)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        try {
                            backgroundLauncher.launch(intent)
                        } catch (e: ActivityNotFoundException) {
                            Toast.makeText(
                                requireContext(),
                                R.string.pref_home_background_failed,
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    } else {
                        HomeBackground.clear(requireContext())
                        Toast.makeText(
                            requireContext(),
                            R.string.pref_home_background_cleared,
                            Toast.LENGTH_SHORT
                        ).show()
                        updateBackgroundSummary()
                    }
                }
                .show()
            true
        }

        findPreference<Preference>("restart")!!.setOnPreferenceClickListener {
            startActivity(RestartActivity.createIntent(requireContext()))
            true
        }

        findPreference<Preference>("reader_settings")!!.setOnPreferenceClickListener {
            parentFragmentManager.commit {
                replace(R.id.container, ReaderSettingsFragment())
                addToBackStack("reader_settings")
            }
            true
        }

        setFragmentResultListener(ThemeManagementFragment.REQUEST_THEME_LIST_UPDATE) { _, bundle ->
            if (bundle.getBoolean(ThemeManagementFragment.REQUEST_THEME_LIST_UPDATE)) {
                findPreference<ThemePreference>("theme_setting")!!.load()
            }
        }
    }
}
