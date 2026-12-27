package jp.hazuki.yuzubrowser.legacy.settings.activity

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import jp.hazuki.yuzubrowser.core.utility.utils.ui
import jp.hazuki.yuzubrowser.legacy.R
import jp.hazuki.yuzubrowser.legacy.speeddial.HomeBackground
import jp.hazuki.yuzubrowser.legacy.speeddial.HomeCustom
import jp.hazuki.yuzubrowser.legacy.speeddial.SpeedDialHtml
import jp.hazuki.yuzubrowser.ui.extensions.registerForStartActivityForResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayInputStream

/**
 * Settings -> 定制: home page customization editor.
 * Top: live preview of the real home page. Bottom: Logo / 搜索框 / 背景 /
 * 主页收藏 / 高级 tabs. Edits go to a draft; 保存 persists via [HomeCustom].
 */
class HomeCustomFragment : Fragment() {

    private lateinit var draft: HomeCustom.Config
    private lateinit var speedDialHtml: SpeedDialHtml
    private var webView: WebView? = null
    private var controls: LinearLayout? = null
    private var tabButtons = mutableListOf<Button>()
    private var currentTab = 0
    private var previewLoaded = false
    private var pickTarget = PICK_LOGO

    private val imageLauncher = registerForStartActivityForResult { result ->
        if (result.resultCode != Activity.RESULT_OK) return@registerForStartActivityForResult
        val uri = result.data?.data ?: return@registerForStartActivityForResult
        val context = requireContext().applicationContext
        ui {
            val saved = withContext(Dispatchers.IO) {
                if (pickTarget == PICK_LOGO) HomeCustom.saveLogo(context, uri)
                else HomeBackground.save(context, uri)
            }
            Toast.makeText(
                context,
                if (saved) R.string.custom_image_saved else R.string.custom_image_failed,
                Toast.LENGTH_SHORT
            ).show()
            if (saved) refreshPreview(full = true)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        val context = requireContext()
        draft = HomeCustom.load(context)
        speedDialHtml = SpeedDialHtml(context)
        val dp = resources.displayMetrics.density
        fun Int.dp() = (this * dp).toInt()

        val root = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

        // top bar: reset / title / save
        val topBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(8.dp(), 4.dp(), 8.dp(), 4.dp())
        }
        topBar.addView(Button(context).apply {
            text = getString(R.string.custom_reset)
            setOnClickListener {
                HomeCustom.reset(context)
                HomeBackground.clear(context)
                draft = HomeCustom.Config()
                showTab(currentTab)
                refreshPreview(full = true)
                Toast.makeText(context, R.string.custom_reset_done, Toast.LENGTH_SHORT).show()
            }
        })
        topBar.addView(TextView(context).apply {
            text = getString(R.string.custom_title)
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        topBar.addView(Button(context).apply {
            text = getString(R.string.custom_save)
            setOnClickListener {
                HomeCustom.save(context, draft)
                Toast.makeText(context, R.string.custom_saved, Toast.LENGTH_SHORT).show()
            }
        })
        root.addView(topBar)
        root.addView(TextView(context).apply {
            text = getString(R.string.custom_preview_hint)
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 4.dp())
        })

        // live preview
        val preview = WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?, request: WebResourceRequest?
                ): Boolean = true // preview only, no navigation

                override fun shouldInterceptRequest(
                    view: WebView?, request: WebResourceRequest?
                ): WebResourceResponse? {
                    val url = request?.url ?: return null
                    if (!"yun".equals(url.scheme, ignoreCase = true)) return null
                    return when (val action = url.schemeSpecificPart ?: return null) {
                        "speeddial" -> {
                            val html = speedDialHtml.previewHtml(draft)
                                .replace(
                                    "</head>",
                                    "<style id=\"draftStyle\">" +
                                        speedDialHtml.previewCss(draft) + "</style></head>"
                                )
                            WebResourceResponse(
                                "text/html", "UTF-8",
                                ByteArrayInputStream(html.toByteArray(Charsets.UTF_8))
                            )
                        }
                        "speeddial/base.css" -> speedDialHtml.baseCss
                        // draft style element carries the custom CSS instead
                        "speeddial/custom.css" -> WebResourceResponse(
                            "text/css", "UTF-8", ByteArrayInputStream(ByteArray(0))
                        )
                        "speeddial/logo.webp" -> speedDialHtml.logo
                        else -> when {
                            action.startsWith("speeddial/logo-custom") -> speedDialHtml.customLogo
                            action.startsWith("speeddial/background") -> speedDialHtml.background
                            action.startsWith("speeddial/img/") -> speedDialHtml.getImage(action)
                            else -> null
                        }
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    previewLoaded = true
                }
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.1f
            )
        }
        webView = preview
        root.addView(preview)

        // controls
        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16.dp(), 8.dp(), 16.dp(), 16.dp())
        }
        controls = panel
        scroll.addView(panel)
        root.addView(scroll)

        // bottom tabs
        val tabBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(4.dp(), 4.dp(), 4.dp(), 8.dp())
        }
        val tabTitles = listOf(
            R.string.custom_tab_logo, R.string.custom_tab_search, R.string.custom_tab_bg,
            R.string.custom_tab_fav, R.string.custom_tab_advanced
        )
        tabButtons.clear()
        tabTitles.forEachIndexed { index, titleRes ->
            val button = Button(context).apply {
                text = getString(titleRes)
                textSize = 13f
                layoutParams = LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                )
                setOnClickListener { showTab(index) }
            }
            tabButtons.add(button)
            tabBar.addView(button)
        }
        root.addView(tabBar)

        showTab(0)
        preview.loadUrl("yun:speeddial")
        return root
    }

    override fun onDestroyView() {
        webView?.destroy()
        webView = null
        controls = null
        previewLoaded = false
        super.onDestroyView()
    }

    private fun refreshPreview(full: Boolean) {
        val view = webView ?: return
        if (full || !previewLoaded) {
            previewLoaded = false
            view.loadUrl("yun:speeddial")
        } else {
            val css = JSONObject.quote(speedDialHtml.previewCss(draft))
            view.evaluateJavascript(
                "var s=document.getElementById('draftStyle');if(s)s.textContent=$css;", null
            )
        }
    }

    private fun showTab(index: Int) {
        currentTab = index
        tabButtons.forEachIndexed { i, button ->
            button.setTextColor(if (i == index) Color.parseColor("#F59A23") else Color.GRAY)
            button.typeface = if (i == index) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        val panel = controls ?: return
        panel.removeAllViews()
        when (index) {
            0 -> buildLogoTab(panel)
            1 -> buildSearchTab(panel)
            2 -> buildBackgroundTab(panel)
            3 -> buildFavoriteTab(panel)
            else -> buildAdvancedTab(panel)
        }
    }

    // ---- tabs ----

    private fun buildLogoTab(panel: LinearLayout) {
        panel.addView(label(R.string.custom_logo_mode))
        panel.addView(choiceRow(
            listOf(
                getString(R.string.custom_logo_default) to HomeCustom.LOGO_DEFAULT,
                getString(R.string.custom_logo_image) to HomeCustom.LOGO_IMAGE,
                getString(R.string.custom_logo_text) to HomeCustom.LOGO_TEXT,
                getString(R.string.custom_logo_none) to HomeCustom.LOGO_NONE
            ), draft.logoMode
        ) { draft.logoMode = it; showTab(currentTab); refreshPreview(full = true) })

        if (draft.logoMode == HomeCustom.LOGO_IMAGE) {
            panel.addView(actionButton(R.string.custom_logo_choose) { pickImage(PICK_LOGO) })
        }
        if (draft.logoMode == HomeCustom.LOGO_TEXT) {
            panel.addView(textInput(draft.logoText, getString(R.string.custom_logo_text_hint)) {
                draft.logoText = it; refreshPreview(full = true)
            })
        }
        panel.addView(slider(R.string.custom_width, 40, 600, draft.logoWidth) {
            draft.logoWidth = it; refreshPreview(full = false)
        })
        panel.addView(slider(R.string.custom_height, 0, 400, draft.logoHeight) {
            draft.logoHeight = it; refreshPreview(full = false)
        })
        panel.addView(slider(R.string.custom_radius, 0, 200, draft.logoRadius) {
            draft.logoRadius = it; refreshPreview(full = false)
        })
    }

    private fun buildSearchTab(panel: LinearLayout) {
        panel.addView(slider(R.string.custom_radius, 0, 60, draft.searchRadius) {
            draft.searchRadius = it; refreshPreview(full = false)
        })
        panel.addView(slider(R.string.custom_search_opacity, 0, 100, draft.searchOpacity) {
            draft.searchOpacity = it; refreshPreview(full = false)
        })
        panel.addView(slider(R.string.custom_search_border, 0, 6, draft.searchBorderWidth) {
            draft.searchBorderWidth = it; refreshPreview(full = false)
        })
        panel.addView(label(R.string.custom_search_style))
        panel.addView(choiceRow(
            listOf(
                getString(R.string.custom_style_frosted) to HomeCustom.SEARCH_FROSTED,
                getString(R.string.custom_style_solid) to HomeCustom.SEARCH_SOLID,
                getString(R.string.custom_style_outline) to HomeCustom.SEARCH_OUTLINE,
                getString(R.string.custom_style_minimal) to HomeCustom.SEARCH_MINIMAL
            ), draft.searchStyle
        ) { draft.searchStyle = it; showTab(currentTab); refreshPreview(full = false) })
    }

    private fun buildBackgroundTab(panel: LinearLayout) {
        panel.addView(label(R.string.custom_bg_color))
        panel.addView(colorRow(draft.bgColor, allowDefault = true) {
            draft.bgColor = it; showTab(currentTab); refreshPreview(full = false)
        })
        panel.addView(label(R.string.custom_bg_image))
        panel.addView(actionButton(R.string.custom_bg_choose) { pickImage(PICK_BG) })
        panel.addView(actionButton(R.string.custom_bg_clear) {
            HomeBackground.clear(requireContext())
            refreshPreview(full = true)
        })
        panel.addView(slider(R.string.custom_bg_overlay, 0, 90, draft.bgOverlayOpacity) {
            draft.bgOverlayOpacity = it; refreshPreview(full = false)
        })
    }

    private fun buildFavoriteTab(panel: LinearLayout) {
        panel.addView(slider(R.string.custom_width, 24, 120, draft.favWidth) {
            draft.favWidth = it; refreshPreview(full = false)
        })
        panel.addView(slider(R.string.custom_height, 24, 120, draft.favHeight) {
            draft.favHeight = it; refreshPreview(full = false)
        })
        panel.addView(slider(R.string.custom_radius, 0, 60, draft.favRadius) {
            draft.favRadius = it; refreshPreview(full = false)
        })
        panel.addView(label(R.string.custom_fav_style))
        panel.addView(choiceRow(
            listOf(
                getString(R.string.custom_fav_shadow) to HomeCustom.FAV_SHADOW,
                getString(R.string.custom_fav_flat) to HomeCustom.FAV_FLAT,
                getString(R.string.custom_fav_outline) to HomeCustom.FAV_OUTLINE
            ), draft.favStyle
        ) { draft.favStyle = it; showTab(currentTab); refreshPreview(full = false) })
        panel.addView(label(R.string.custom_fav_icon_bg))
        panel.addView(colorRow(draft.favIconBg, allowDefault = false) {
            draft.favIconBg = it; showTab(currentTab); refreshPreview(full = false)
        })
        panel.addView(label(R.string.custom_fav_name_color))
        panel.addView(colorRow(draft.favNameColor, allowDefault = true) {
            draft.favNameColor = it; showTab(currentTab); refreshPreview(full = false)
        })
    }

    private fun buildAdvancedTab(panel: LinearLayout) {
        panel.addView(label(R.string.custom_search_position))
        panel.addView(choiceRow(
            listOf(
                getString(R.string.custom_pos_top) to HomeCustom.POS_TOP,
                getString(R.string.custom_pos_middle) to HomeCustom.POS_MIDDLE,
                getString(R.string.custom_pos_bottom) to HomeCustom.POS_BOTTOM
            ), draft.searchPosition
        ) { draft.searchPosition = it; showTab(currentTab); refreshPreview(full = false) })
        panel.addView(label(R.string.custom_search_effect))
        panel.addView(choiceRow(
            listOf(
                getString(R.string.custom_effect_none) to HomeCustom.EFFECT_NONE,
                getString(R.string.custom_style_frosted) to HomeCustom.EFFECT_FROSTED,
                getString(R.string.custom_effect_glow) to HomeCustom.EFFECT_GLOW
            ), draft.searchEffect
        ) { draft.searchEffect = it; showTab(currentTab); refreshPreview(full = false) })
        panel.addView(slider(R.string.custom_area_width, 280, 900, draft.areaWidth) {
            draft.areaWidth = it; refreshPreview(full = false)
        })
        panel.addView(slider(R.string.custom_area_top, 0, 160, draft.areaTopPadding) {
            draft.areaTopPadding = it; refreshPreview(full = false)
        })
        panel.addView(label(R.string.custom_css))
        panel.addView(textInput(draft.customCss, getString(R.string.custom_css_hint), multiLine = true) {
            draft.customCss = it; refreshPreview(full = false)
        })
        panel.addView(switchRow(R.string.custom_hide_add, draft.hideAddIcon) {
            draft.hideAddIcon = it; refreshPreview(full = false)
        })
        panel.addView(actionButton(R.string.custom_clear_icons) {
            HomeCustom.clearLogo(requireContext())
            if (draft.logoMode == HomeCustom.LOGO_IMAGE) draft.logoMode = HomeCustom.LOGO_DEFAULT
            Toast.makeText(requireContext(), R.string.custom_clear_icons_done, Toast.LENGTH_SHORT).show()
            refreshPreview(full = true)
        })
    }

    private fun pickImage(target: Int) {
        pickTarget = target
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            type = "image/*"
            addCategory(Intent.CATEGORY_OPENABLE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            imageLauncher.launch(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, R.string.custom_image_failed, Toast.LENGTH_SHORT).show()
        }
    }

    // ---- control helpers ----

    private fun label(res: Int): TextView = TextView(requireContext()).apply {
        text = getString(res)
        textSize = 14f
        typeface = Typeface.DEFAULT_BOLD
        setPadding(0, 14, 0, 6)
    }

    private fun slider(
        labelRes: Int, min: Int, max: Int, value: Int, onChange: (Int) -> Unit
    ): View {
        val context = requireContext()
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 6, 0, 6)
        }
        row.addView(TextView(context).apply {
            text = getString(labelRes)
            textSize = 14f
            layoutParams = LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f
            )
        })
        val valueText = TextView(context).apply {
            text = value.toString()
            textSize = 14f
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.5f
            )
        }
        row.addView(SeekBar(context).apply {
            this.max = max - min
            progress = value.coerceIn(min, max) - min
            layoutParams = LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f
            )
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val v = progress + min
                    valueText.text = v.toString()
                    if (fromUser) onChange(v)
                }

                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        })
        row.addView(valueText)
        return row
    }

    private fun choiceRow(
        options: List<Pair<String, Int>>, selected: Int, onPick: (Int) -> Unit
    ): View {
        val context = requireContext()
        val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        for ((title, value) in options) {
            row.addView(Button(context).apply {
                text = title
                textSize = 13f
                if (value == selected) {
                    setTextColor(Color.WHITE)
                    background = GradientDrawable().apply {
                        cornerRadius = 24f
                        setColor(Color.parseColor("#F59A23"))
                    }
                }
                setOnClickListener { onPick(value) }
            })
        }
        return HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        }
    }

    private fun colorRow(selected: Int, allowDefault: Boolean, onPick: (Int) -> Unit): View {
        val context = requireContext()
        val dp = resources.displayMetrics.density
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        if (allowDefault) {
            row.addView(Button(context).apply {
                text = getString(R.string.custom_bg_default)
                textSize = 13f
                if (selected == 0) setTextColor(Color.parseColor("#F59A23"))
                setOnClickListener { onPick(0) }
            })
        }
        val colors = listOf(
            0xFFFFFFFF, 0xFFEEEEEE, 0xFFFFF3E0, 0xFFE3F2FD, 0xFFE8F5E9,
            0xFFFCE4EC, 0xFFF59A23, 0xFF306EFF, 0xFF11AB60, 0xFF333333, 0xFF000000
        )
        for (color in colors) {
            val value = color.toInt()
            row.addView(View(context).apply {
                val size = (34 * dp).toInt()
                layoutParams = LinearLayout.LayoutParams(size, size).apply {
                    marginEnd = (8 * dp).toInt()
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(value)
                    setStroke(
                        if (value == selected) (3 * dp).toInt() else (1 * dp).toInt(),
                        if (value == selected) Color.parseColor("#F59A23") else Color.LTGRAY
                    )
                }
                setOnClickListener { onPick(value) }
            })
        }
        return HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        }
    }

    private fun textInput(
        initial: String, hintText: String, multiLine: Boolean = false,
        onChange: (String) -> Unit
    ): View = EditText(requireContext()).apply {
        setText(initial)
        hint = hintText
        textSize = 14f
        if (multiLine) {
            minLines = 3
            gravity = Gravity.TOP
        } else {
            setSingleLine(true)
        }
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                onChange(s?.toString() ?: "")
            }
        })
    }

    private fun switchRow(labelRes: Int, checked: Boolean, onChange: (Boolean) -> Unit): View {
        val context = requireContext()
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 10, 0, 10)
            addView(TextView(context).apply {
                text = getString(labelRes)
                textSize = 14f
                layoutParams = LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                )
            })
            addView(Switch(context).apply {
                isChecked = checked
                setOnCheckedChangeListener { _, isChecked -> onChange(isChecked) }
            })
        }
    }

    private fun actionButton(labelRes: Int, onClick: () -> Unit): View =
        Button(requireContext()).apply {
            text = getString(labelRes)
            setOnClickListener { onClick() }
        }

    private companion object {
        const val PICK_LOGO = 0
        const val PICK_BG = 1
    }
}
