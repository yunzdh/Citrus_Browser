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

package jp.hazuki.yuzubrowser.legacy.speeddial

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.webkit.WebResourceResponse
import jp.hazuki.yuzubrowser.core.utility.extensions.getNoCacheResponse
import jp.hazuki.yuzubrowser.core.utility.utils.FileUtils
import jp.hazuki.yuzubrowser.core.utility.utils.IOUtils
import jp.hazuki.yuzubrowser.legacy.R
import jp.hazuki.yuzubrowser.legacy.utils.HtmlUtils
import jp.hazuki.yuzubrowser.ui.settings.AppPrefs
import java.io.*
import java.nio.charset.StandardCharsets

class SpeedDialHtml(context: Context) {

    private val cache: File
    private val cacheIndex: File

    private val manager: SpeedDialManager
    private val context: Context = context.applicationContext

    init {
        val cacheFolder = File(context.cacheDir, FOLDER)

        cache = File(cacheFolder, "cache")
        cacheIndex = File(cacheFolder, "index")

        manager = SpeedDialManager(context.applicationContext)
    }

    val baseCss: WebResourceResponse
        get() = WebResourceResponse("text/css", "UTF-8", context.resources.openRawResource(R.raw.speeddial_css))

    val logo: WebResourceResponse
        get() = WebResourceResponse("image/webp", null, context.resources.openRawResource(R.raw.speeddial_logo))

    val background: WebResourceResponse?
        get() = HomeBackground.response(context)

    val customCss: WebResourceResponse
        get() {
            val builder = StringBuilder(400)

            if (!AppPrefs.speeddial_show_header.get())
                builder.append(".browserName{display:none}")

            if (!AppPrefs.speeddial_show_search.get())
                builder.append("#searchBox{display:none}")

            if (!AppPrefs.speeddial_show_icon.get())
                builder.append(".box img{display:none;}")

            // portrait
            val pColumn = AppPrefs.speeddial_column.get()
            builder.append("@media screen and (orientation:portrait){.linkBox{max-width:")
                .append(AppPrefs.speeddial_column_width.get() * pColumn).append("px}")
            // = (100 - marginSize * (column + 1) * 2 + 2 * marginSize) / column
            builder.append(".box{width:").append((100f - 2f * pColumn) / pColumn).append("%}")
            builder.append(".box:nth-child(n+").append(pColumn + 1).append("){order:1}}")

            // landscape
            val lColumn = AppPrefs.speeddial_column_landscape.get()
            builder.append("@media screen and (orientation:landscape){.linkBox{max-width:")
                .append(AppPrefs.speeddial_column_width.get() * lColumn).append("px}")
            // = (100 - marginSize * (column + 1) * 2 + 2 * marginSize) / column
            builder.append(".box{width:").append((100f - 2f * lColumn) / lColumn).append("%}")
            builder.append(".box:nth-child(n+").append(lColumn + 1).append("){order:1}}")

            val fontSize = AppPrefs.font_size.speeddial_item.get()
            if (fontSize >= 0) {
                builder.append(".name{font-size:").append(getFontSize(fontSize)).append("}")
            }

            val dark = AppPrefs.speeddial_dark_theme.get()
            if (dark) {
                builder.append(DARK_THEME)
            }

            when (AppPrefs.speeddial_layout.get()) {
                1 -> builder.append(SMALL_ICON)
            }

            // Custom background image last so it wins over theme defaults:
            // photo + translucent overlay keeps search/shortcuts readable.
            if (HomeBackground.exists(context)) {
                val overlay = if (dark) "rgba(0,0,0,.38)" else "rgba(255,255,255,.38)"
                val nameColor = if (dark) "#fff" else "#333"
                val shadow = if (dark) "0 1px 6px rgba(0,0,0,.8)" else "0 1px 6px rgba(255,255,255,.9)"
                builder.append("body{background-image:url(\"yun:speeddial/background?v=")
                    .append(HomeBackground.lastModified(context))
                    .append("\");background-size:cover;background-position:center;")
                    .append("background-repeat:no-repeat;background-attachment:fixed}")
                    .append("body::before{content:\"\";position:fixed;inset:0;background:")
                    .append(overlay).append(";pointer-events:none;z-index:0}")
                    .append(".outer,.linkBox{position:relative;z-index:1}")
                    .append(".name{color:").append(nameColor).append(";text-shadow:").append(shadow).append("}")
                    .append(".logo{mix-blend-mode:normal;filter:drop-shadow(").append(shadow).append(")}")
                    .append(".search{background-color:")
                    .append(if (dark) "rgba(59,59,59,.65)" else "rgba(255,255,255,.65)").append("}")
            }

            return getNoCacheResponse("text/css", builder)
        }

    private fun buildHtml(): StringBuilder {
        seedDefaultsIfEmpty()
        val index = manager.indexData
        val builder = StringBuilder(8000)
        builder.append(getResourceString(context, R.raw.speeddial_start))

        for ((id, url, title, updateTime) in index) {
            builder.append("<div class=\"box\" data-id=\"")
                .append(id)
                .append("\" data-title=\"")
                .append(HtmlUtils.sanitize(title))
                .append("\"><a href=\"")
                .append(HtmlUtils.sanitize(url))
                .append("\"><img src=\"yun:speeddial/img/")
                .append(id)
                .append("?")
                .append(updateTime)
                .append("\" /><div class=\"name\">")
                .append(HtmlUtils.sanitize(title))
                .append("</div></a></div>")
        }

        builder.append("<div class=\"box\"><a href=\"yun:speeddial-add\">")
            .append("<div class=\"addIcon\">+</div><div class=\"name\">")
            .append(HtmlUtils.sanitize(context.getString(R.string.speeddial_add)))
            .append("</div></a></div>")

        builder.append(getResourceString(context, R.raw.speeddial_end))
        return builder
    }

    private fun createCache(context: Context): CharSequence {
        val time = System.currentTimeMillis()
        val builder = buildHtml()

        if (!cache.parentFile!!.exists())
            cache.parentFile!!.mkdirs()

        try {
            FileOutputStream(cache).use { fos -> fos.write(builder.toString().toByteArray(StandardCharsets.UTF_8)) }
        } catch (e: IOException) {
            e.printStackTrace()
            return builder
        }

        try {
            FileOutputStream(cacheIndex).use { fos -> fos.write(time.toString().toByteArray(StandardCharsets.UTF_8)) }
        } catch (e: IOException) {
            e.printStackTrace()
        }

        return builder
    }

    // First run (empty list): seed common sites once. The flag keeps
    // them from coming back after the user deletes every shortcut.
    private fun seedDefaultsIfEmpty() {
        val prefs = context.getSharedPreferences("citrus_speeddial", Context.MODE_PRIVATE)
        if (prefs.getBoolean("seeded", false)) return
        prefs.edit().putBoolean("seeded", true).apply()
        if (manager.indexData.isNotEmpty()) return
        val defaults = listOf(
            Triple("百度", "https://www.baidu.com", 0xFF306EFF.toInt()),
            Triple("必应", "https://www.bing.com", 0xFF008373.toInt()),
            Triple("GitHub", "https://github.com", 0xFF24292F.toInt()),
            Triple("哔哩哔哩", "https://www.bilibili.com", 0xFFFB7299.toInt()),
            Triple("知乎", "https://www.zhihu.com", 0xFF0066FF.toInt()),
            Triple("微博", "https://weibo.com", 0xFFE6162D.toInt()),
            Triple("酷安", "https://www.coolapk.com", 0xFF11AB60.toInt()),
            Triple("维基百科", "https://zh.wikipedia.org", 0xFF636466.toInt())
        )
        for ((title, url, color) in defaults) {
            manager.update(SpeedDial(url, title, WebIcon.createIcon(letterIcon(title, color)), true))
        }
    }

    private fun letterIcon(title: String, color: Int): Bitmap {
        val size = 200
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = color
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint)
        paint.color = Color.WHITE
        paint.textSize = size * 0.42f
        paint.textAlign = Paint.Align.CENTER
        val letter = title.firstOrNull()?.toString() ?: ""
        val y = size / 2f - (paint.descent() + paint.ascent()) / 2f
        canvas.drawText(letter, size / 2f, y, paint)
        return bitmap
    }

    fun createResponse(): WebResourceResponse {

        if (cacheIndex.exists() && cache.exists()) {
            try {
                val time = IOUtils.readFile(cacheIndex, "UTF-8").toLong()
                if (manager.listUpdateTime < time) {
                    return getNoCacheResponse("text/html", FileInputStream(cache))
                }
            } catch (e: NumberFormatException) {
                e.printStackTrace()
            } catch (e: IOException) {
                e.printStackTrace()
            }

        }
        return getNoCacheResponse("text/html", createCache(context))
    }

    fun getImage(path: String): WebResourceResponse? {
        val index = path.indexOf('?')
        if (index < 14) return null

        val id = path.substring(14, index)
        val image = manager.getImage(id) ?: return null

        return WebResourceResponse("image/png", null, ByteArrayInputStream(image))
    }

    private fun getResourceString(context: Context, id: Int): String {
        return IOUtils.readString(context.resources.openRawResource(id))
    }

    private fun getFontSize(size: Int): String {
        return when (size) {
            0 -> "42%"
            1 -> "50%"
            2 -> "60%"
            3 -> "75%"
            4 -> "88.8%"
            5 -> "100%"
            6 -> "120%"
            else -> "75%"
        }
    }

    companion object {
        private const val FOLDER = "speeddial_v9"

        private const val DARK_THEME = "body{background-color:#2a2a2a}.browserName{color:#f0f0f0}" +
                ".logo{filter:none;mix-blend-mode:normal}" +
                ".search{color:#ddd;box-shadow:0 4px 24px rgba(0,0,0,.45),inset 0 1px 0 rgba(255,255,255,.14);background-color:rgba(59,59,59,.55);border-color:rgba(255,255,255,.18)}" +
                ".addIcon{background-color:#404040;color:#bbb}" +
                ".name{color:#f5f5f5}footer a{color:#afafaf}"

        private const val SMALL_ICON = ".box{position:relative}img{position:absolute;top:0;bottom:0;" +
                "width:20px;margin:auto 3px}.name{width:auto;-webkit-line-clamp:1;margin:10px 0 10px 26px}"

        @JvmStatic
        fun clearCache(context: Context) {
            FileUtils.deleteFile(File(context.cacheDir, FOLDER))
        }
    }
}
