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

import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.*
import android.widget.*
import jp.hazuki.yuzubrowser.core.utility.extensions.convertDpToFloatPx
import jp.hazuki.yuzubrowser.core.utility.utils.FontUtils
import jp.hazuki.yuzubrowser.legacy.R
import jp.hazuki.yuzubrowser.legacy.action.ActionList
import jp.hazuki.yuzubrowser.legacy.action.ActionNameArray
import jp.hazuki.yuzubrowser.legacy.action.manager.ActionController
import jp.hazuki.yuzubrowser.legacy.action.manager.ActionIconManager
import jp.hazuki.yuzubrowser.ui.app.ThemeActivity
import jp.hazuki.yuzubrowser.ui.settings.AppPrefs

typealias OnMenuCloseListener = () -> Unit

class MenuWindow(context: ThemeActivity, actionList: ActionList, controller: ActionController, iconManager: ActionIconManager) : PopupWindow.OnDismissListener {

    private val window = PopupWindow(context)
    private val handler = Handler(Looper.getMainLooper())
    private var locking = false
    private var mListener: OnMenuCloseListener? = null

    init {
        val inflater = LayoutInflater.from(context)
        val v = inflater.inflate(R.layout.drop_down_list, null) as ScrollView
        val layout = v.findViewById<GridLayout>(R.id.items)
        val array = ActionNameArray(context)

        window.contentView = v
        window.isOutsideTouchable = true
        window.height = LinearLayout.LayoutParams.WRAP_CONTENT
        window.width = LinearLayout.LayoutParams.MATCH_PARENT
        window.setBackgroundDrawable(context.getDrawable(R.drawable.menu_drop_down_background))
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
        for (action in actionList) {
            val child = inflater.inflate(R.layout.menu_list_item, v, false)
            val icon = child.findViewById<ImageView>(R.id.iconImageView)
            val name = child.findViewById<TextView>(R.id.actionNameTextView)
            if (fontSize >= 0) {
                // Grid cells are narrow; cap the label size so it stays on one line.
                name.textSize = minOf(fontSize, 14).toFloat()
            }
            child.setOnClickListener {
                controller.run(action)
                window.dismiss()
            }
            if (AppPrefs.menu_icon.get()) {
                icon.setImageDrawable(iconManager[action])
            } else {
                icon.visibility = View.GONE
            }
            name.text = action.toString(array)
            val params = GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED),
                GridLayout.spec(GridLayout.UNDEFINED, 1f)
            )
            params.width = 0
            params.height = GridLayout.LayoutParams.WRAP_CONTENT
            layout.addView(child, params)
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
