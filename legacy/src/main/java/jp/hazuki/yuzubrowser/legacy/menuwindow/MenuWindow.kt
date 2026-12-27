/*
 * Copyright (C) 2017-2019 Hazuki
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

package jp.hazuki.yuzubrowser.legacy.menuwindow

import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.*
import android.widget.*
import androidx.appcompat.app.AlertDialog
import jp.hazuki.yuzubrowser.core.utility.extensions.convertDpToFloatPx
import jp.hazuki.yuzubrowser.core.utility.utils.FontUtils
import jp.hazuki.yuzubrowser.legacy.R
import jp.hazuki.yuzubrowser.legacy.action.ActionList
import jp.hazuki.yuzubrowser.legacy.action.ActionNameArray
import jp.hazuki.yuzubrowser.legacy.action.manager.ActionController
import jp.hazuki.yuzubrowser.legacy.action.manager.ActionIconManager
import jp.hazuki.yuzubrowser.search.model.provider.SearchSuggestProviders
import jp.hazuki.yuzubrowser.search.model.provider.SearchUrl
import jp.hazuki.yuzubrowser.search.repository.SearchUrlManager
import jp.hazuki.yuzubrowser.ui.BrowserApplication
import jp.hazuki.yuzubrowser.ui.app.ThemeActivity
import jp.hazuki.yuzubrowser.ui.settings.AppPrefs
import jp.hazuki.yuzubrowser.ui.widget.FrostedGlass
import eightbitlab.com.blurview.BlurView
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.util.TypedValue

typealias OnMenuCloseListener = () -> Unit

class MenuWindow(context: ThemeActivity, actionList: ActionList, controller: ActionController, iconManager: ActionIconManager) : PopupWindow.OnDismissListener {

    private val window = PopupWindow(context)
    private val handler = Handler(Looper.getMainLooper())
    private var locking = false
    private var mListener: OnMenuCloseListener? = null

    init {
        val inflater = LayoutInflater.from(context)
        val v = inflater.inflate(R.layout.drop_down_list, null) as BlurView
        val layout = v.findViewById<GridLayout>(R.id.items)

        // Frosted glass panel: blur the page behind the menu under a
        // translucent tint of the theme background color.
        val bgValue = TypedValue()
        context.theme.resolveAttribute(android.R.attr.colorBackground, bgValue, true)
        val bgColor = if (bgValue.type in TypedValue.TYPE_FIRST_COLOR_INT..TypedValue.TYPE_LAST_COLOR_INT)
            bgValue.data else Color.WHITE
        val decor = context.window.decorView as? ViewGroup
        if (decor != null) {
            FrostedGlass.setup(v, decor,
                FrostedGlass.translucent(bgColor, 0xB8),
                frameClearDrawable = decor.background)
        } else {
            FrostedGlass.setOverlayColor(v, FrostedGlass.translucent(bgColor, 0xE6))
        }
        FrostedGlass.roundTopCorners(v, context.convertDpToFloatPx(24))
        val array = ActionNameArray(context)

        window.contentView = v
        window.isOutsideTouchable = true
        window.height = LinearLayout.LayoutParams.WRAP_CONTENT
        window.width = LinearLayout.LayoutParams.MATCH_PARENT
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.elevation = context.convertDpToFloatPx(10)
        window.setOnDismissListener(this)
        window.contentView.isFocusableInTouchMode = true
        window.contentView.setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_MENU && event.repeatCount == 0 && event.action == KeyEvent.ACTION_DOWN) {
                dismiss()
                return@setOnKeyListener true
            }
            false
        }

        val fontSize = FontUtils.getTextSize(AppPrefs.font_size.menu.get())

        fun addMenuItem(iconDrawable: Drawable?, label: String, onClick: () -> Unit) {
            val child = inflater.inflate(R.layout.menu_list_item, v, false)
            val icon = child.findViewById<ImageView>(R.id.iconImageView)
            val name = child.findViewById<TextView>(R.id.actionNameTextView)
            if (fontSize >= 0) {
                // Grid cells are narrow; cap the label size so it stays on one line.
                name.textSize = minOf(fontSize, 14).toFloat()
            }
            child.setOnClickListener {
                onClick()
                window.dismiss()
            }
            if (AppPrefs.menu_icon.get()) {
                icon.setImageDrawable(iconDrawable)
            } else {
                icon.visibility = View.GONE
            }
            name.text = label
            val params = GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED),
                GridLayout.spec(GridLayout.UNDEFINED, 1f)
            )
            params.width = 0
            params.height = GridLayout.LayoutParams.WRAP_CONTENT
            layout.addView(child, params)
        }

        for (action in actionList) {
            if (action.any { it is jp.hazuki.yuzubrowser.legacy.action.item.CustomMenuSingleAction }) continue
            addMenuItem(iconManager[action], action.toString(array) ?: "") {
                controller.run(action)
            }
        }
        addMenuItem(
            context.getDrawable(R.drawable.ic_search_white_24dp),
            context.getString(R.string.menu_search_engine)
        ) {
            showSearchEngineDialog(context)
        }
        if (AppPrefs.fullscreen.get()) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                window.contentView.windowInsetsController?.apply {
                    hide(
                        WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars()
                    )
                    systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                }
            } else {
                @Suppress("DEPRECATION")
                setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY)
            }
        }
    }

    private fun showSearchEngineDialog(context: ThemeActivity) {
        val moshi = (context.applicationContext as BrowserApplication).moshi
        val manager = SearchUrlManager(context, moshi)
        val providers = SearchSuggestProviders(manager.load())
        if (providers.size == 0) {
            // searchUrl.json missing/corrupt: fall back to the built-in defaults,
            // same seeding as AppData on first launch. Persisted on selection.
            val urls = context.resources.getStringArray(R.array.default_search_url)
            val titles = context.resources.getStringArray(R.array.default_search_url_name)
            val colors = context.resources.getIntArray(R.array.default_search_url_color)
            for (i in urls.indices) {
                providers.add(SearchUrl(titles[i], urls[i], colors[i]))
            }
        }
        if (providers.size == 0) {
            Toast.makeText(context, R.string.search_engine_error, Toast.LENGTH_SHORT).show()
            return
        }

        // The engine actually used for searches is AppPrefs.search_url; mark that
        // one, falling back to the stored selectedId if it matches no entry.
        val currentUrl = AppPrefs.search_url.get()
        var checkedIndex = providers.items.indexOfFirst { it.url == currentUrl }
        if (checkedIndex < 0) {
            checkedIndex = providers.getSelectedIndex()
        }

        val titles = providers.items.map { it.title }.toTypedArray()
        AlertDialog.Builder(context)
            .setTitle(R.string.menu_search_engine)
            .setSingleChoiceItems(titles, checkedIndex) { dialog, which ->
                val selected = providers[which]
                providers.selectedId = selected.id
                manager.save(providers.toSettings())
                AppPrefs.search_url.set(selected.url)
                AppPrefs.commit(context, AppPrefs.search_url)
                Toast.makeText(
                    context,
                    context.getString(R.string.search_engine_switched, selected.title),
                    Toast.LENGTH_SHORT
                ).show()
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    fun show(root: View, @Suppress("UNUSED_PARAMETER") gravity: Int) {
        showBottomPanel(root)
    }

    fun showAsDropDown(anchor: View) {
        showBottomPanel(anchor.rootView)
    }

    private fun showBottomPanel(root: View) {
        if (!locking) {
            //This is a magic!
            window.isFocusable = false

            window.showAtLocation(root, Gravity.BOTTOM, 0, 0)

            //Reset focusable
            window.isFocusable = true
        }
    }

    fun setSystemUiVisibility(flags: Int) {
        @Suppress("DEPRECATION")
        window.contentView.systemUiVisibility = flags
    }

    val isShowing: Boolean
        get() = window.isShowing

    fun dismiss() {
        window.dismiss()
    }

    fun setListener(listener: OnMenuCloseListener) {
        mListener = listener
    }

    override fun onDismiss() {
        locking = true
        handler.postDelayed(lock, 50)

        mListener?.invoke()
    }

    private val lock = { locking = false }
}
