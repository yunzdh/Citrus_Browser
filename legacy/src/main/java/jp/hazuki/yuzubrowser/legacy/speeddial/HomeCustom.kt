package jp.hazuki.yuzubrowser.legacy.speeddial

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.webkit.WebResourceResponse
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Home (speed dial) customization edited from Settings -> 定制.
 * The editor works on a draft [Config]; only [save] persists it, and the
 * home page CSS is generated from the saved config.
 */
object HomeCustom {

    private const val PREFS = "citrus_home_custom"
    private const val LOGO_FILE = "home_logo.jpg"

    data class Config(
        var logoMode: Int = LOGO_DEFAULT,
        var logoText: String = "Citrus",
        var logoWidth: Int = 260,
        var logoHeight: Int = 0, // 0 = auto
        var logoRadius: Int = 0,
        var searchRadius: Int = 26,
        var searchOpacity: Int = 55, // percent
        var searchBorderWidth: Int = 1,
        var searchStyle: Int = SEARCH_FROSTED,
        var bgColor: Int = 0, // 0 = theme default
        var bgOverlayOpacity: Int = 38, // percent, over background image
        var favWidth: Int = 56,
        var favHeight: Int = 56,
        var favRadius: Int = 28,
        var favStyle: Int = FAV_SHADOW,
        var favIconBg: Int = 0xFFFFFFFF.toInt(),
        var favNameColor: Int = 0, // 0 = theme default
        var searchPosition: Int = POS_TOP,
        var searchEffect: Int = EFFECT_FROSTED,
        var areaWidth: Int = 440,
        var areaTopPadding: Int = 12,
        var customCss: String = "",
        var hideAddIcon: Boolean = false
    )

    const val LOGO_DEFAULT = 0
    const val LOGO_IMAGE = 1
    const val LOGO_TEXT = 2
    const val LOGO_NONE = 3

    const val SEARCH_FROSTED = 0
    const val SEARCH_SOLID = 1
    const val SEARCH_OUTLINE = 2
    const val SEARCH_MINIMAL = 3

    const val FAV_SHADOW = 0
    const val FAV_FLAT = 1
    const val FAV_OUTLINE = 2

    const val POS_TOP = 0
    const val POS_MIDDLE = 1
    const val POS_BOTTOM = 2

    const val EFFECT_NONE = 0
    const val EFFECT_FROSTED = 1
    const val EFFECT_GLOW = 2

    fun load(context: Context): Config {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val d = Config()
        return Config(
            logoMode = p.getInt("logoMode", d.logoMode),
            logoText = p.getString("logoText", d.logoText) ?: d.logoText,
            logoWidth = p.getInt("logoWidth", d.logoWidth),
            logoHeight = p.getInt("logoHeight", d.logoHeight),
            logoRadius = p.getInt("logoRadius", d.logoRadius),
            searchRadius = p.getInt("searchRadius", d.searchRadius),
            searchOpacity = p.getInt("searchOpacity", d.searchOpacity),
            searchBorderWidth = p.getInt("searchBorderWidth", d.searchBorderWidth),
            searchStyle = p.getInt("searchStyle", d.searchStyle),
            bgColor = p.getInt("bgColor", d.bgColor),
            bgOverlayOpacity = p.getInt("bgOverlayOpacity", d.bgOverlayOpacity),
            favWidth = p.getInt("favWidth", d.favWidth),
            favHeight = p.getInt("favHeight", d.favHeight),
            favRadius = p.getInt("favRadius", d.favRadius),
            favStyle = p.getInt("favStyle", d.favStyle),
            favIconBg = p.getInt("favIconBg", d.favIconBg),
            favNameColor = p.getInt("favNameColor", d.favNameColor),
            searchPosition = p.getInt("searchPosition", d.searchPosition),
            searchEffect = p.getInt("searchEffect", d.searchEffect),
            areaWidth = p.getInt("areaWidth", d.areaWidth),
            areaTopPadding = p.getInt("areaTopPadding", d.areaTopPadding),
            customCss = p.getString("customCss", d.customCss) ?: "",
            hideAddIcon = p.getBoolean("hideAddIcon", d.hideAddIcon)
        )
    }

    fun save(context: Context, c: Config) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt("logoMode", c.logoMode)
            .putString("logoText", c.logoText)
            .putInt("logoWidth", c.logoWidth)
            .putInt("logoHeight", c.logoHeight)
            .putInt("logoRadius", c.logoRadius)
            .putInt("searchRadius", c.searchRadius)
            .putInt("searchOpacity", c.searchOpacity)
            .putInt("searchBorderWidth", c.searchBorderWidth)
            .putInt("searchStyle", c.searchStyle)
            .putInt("bgColor", c.bgColor)
            .putInt("bgOverlayOpacity", c.bgOverlayOpacity)
            .putInt("favWidth", c.favWidth)
            .putInt("favHeight", c.favHeight)
            .putInt("favRadius", c.favRadius)
            .putInt("favStyle", c.favStyle)
            .putInt("favIconBg", c.favIconBg)
            .putInt("favNameColor", c.favNameColor)
            .putInt("searchPosition", c.searchPosition)
            .putInt("searchEffect", c.searchEffect)
            .putInt("areaWidth", c.areaWidth)
            .putInt("areaTopPadding", c.areaTopPadding)
            .putString("customCss", c.customCss)
            .putBoolean("hideAddIcon", c.hideAddIcon)
            .putLong("updated", System.currentTimeMillis())
            .apply()
        SpeedDialHtml.clearCache(context)
    }

    fun updatedAt(context: Context): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("updated", 0L)

    fun reset(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear()
            .putLong("updated", System.currentTimeMillis()).apply()
        clearLogo(context)
        SpeedDialHtml.clearCache(context)
    }

    // ---- custom logo image (same decode rules as HomeBackground) ----

    fun logoFile(context: Context): File = File(context.filesDir, LOGO_FILE)

    fun logoExists(context: Context): Boolean =
        logoFile(context).let { it.isFile && it.length() > 0 }

    fun clearLogo(context: Context) {
        logoFile(context).delete()
    }

    fun logoResponse(context: Context): WebResourceResponse? {
        val file = logoFile(context)
        if (!file.isFile || file.length() == 0L) return null
        return WebResourceResponse("image/jpeg", null, FileInputStream(file))
    }

    fun saveLogo(context: Context, uri: Uri): Boolean {
        var bitmap: Bitmap? = null
        return try {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            val boundsStream = resolver.openInputStream(uri) ?: return false
            boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= 1024 ||
                bounds.outHeight / (sample * 2) >= 1024
            ) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            bitmap = resolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, options)
            } ?: return false
            bitmap = rotateIfNeeded(context, uri, bitmap)
            val temp = File(context.filesDir, "$LOGO_FILE.tmp")
            val written = FileOutputStream(temp).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
            }
            if (!written) {
                temp.delete(); return false
            }
            val target = logoFile(context)
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                temp.delete(); return false
            }
            true
        } catch (e: Exception) {
            false
        } catch (e: OutOfMemoryError) {
            false
        } finally {
            bitmap?.recycle()
        }
    }

    private fun rotateIfNeeded(context: Context, uri: Uri, bitmap: Bitmap): Bitmap {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return bitmap
        val orientation = try {
            context.contentResolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (e: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return bitmap
        }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }

    // ---- CSS generation ----

    private fun hex(color: Int): String = String.format("#%06X", color and 0xFFFFFF)

    private fun rgba(color: Int, alphaPercent: Int): String {
        val a = (alphaPercent.coerceIn(0, 100) / 100f).toString()
        return "rgba(${(color shr 16) and 0xFF},${(color shr 8) and 0xFF},${color and 0xFF},$a)"
    }

    /**
     * CSS for [c] appended after the base + theme CSS. [hasBgImage] adds the
     * photo background with an overlay of [Config.bgOverlayOpacity].
     */
    fun css(c: Config, dark: Boolean, hasBgImage: Boolean, bgVersion: Long): String {
        val b = StringBuilder(1200)

        // area
        b.append(".outer,.linkBox{max-width:").append(c.areaWidth.coerceIn(280, 900)).append("px}")
        b.append(".browserName{margin-top:").append(c.areaTopPadding.coerceIn(0, 160)).append("px}")

        // background
        if (c.bgColor != 0 && !hasBgImage) {
            b.append("body{background-color:").append(hex(c.bgColor)).append("}")
        }
        if (hasBgImage) {
            val overlay = if (dark) rgba(0x000000, c.bgOverlayOpacity)
            else rgba(0xFFFFFF, c.bgOverlayOpacity)
            val nameColor = if (dark) "#fff" else "#333"
            val shadow = if (dark) "0 1px 6px rgba(0,0,0,.8)" else "0 1px 6px rgba(255,255,255,.9)"
            b.append("body{background-image:url(\"yun:speeddial/background?v=").append(bgVersion)
                .append("\");background-size:cover;background-position:center;")
                .append("background-repeat:no-repeat;background-attachment:fixed}")
                .append("body::before{content:\"\";position:fixed;inset:0;background:")
                .append(overlay).append(";pointer-events:none;z-index:0}")
                .append(".outer,.linkBox{position:relative;z-index:1}")
                .append(".name{color:").append(nameColor).append(";text-shadow:").append(shadow).append("}")
                .append(".logo{mix-blend-mode:normal;filter:drop-shadow(").append(shadow).append(")}")
        }

        // logo
        when (c.logoMode) {
            LOGO_NONE -> b.append(".browserName{display:none}")
            LOGO_TEXT -> b.append(".logoText{font-size:44px;font-weight:600;color:")
                .append(if (dark) "#f5f5f5" else "#f59a23").append(";letter-spacing:1px}")
        }
        if (c.logoMode == LOGO_DEFAULT || c.logoMode == LOGO_IMAGE) {
            b.append(".logo{width:").append(c.logoWidth.coerceIn(40, 600)).append("px;max-width:90%;")
            if (c.logoHeight > 0) {
                b.append("height:").append(c.logoHeight.coerceIn(20, 400))
                    .append("px;object-fit:contain;")
            }
            b.append("border-radius:").append(c.logoRadius.coerceIn(0, 200)).append("px}")
            if (c.logoMode == LOGO_IMAGE) b.append(".logo{mix-blend-mode:normal}")
        }

        // search box
        val searchBg = if (dark) 0x3B3B3B else 0xFFFFFF
        b.append(".search{border-radius:").append(c.searchRadius.coerceIn(0, 60)).append("px;")
        when (c.searchStyle) {
            SEARCH_SOLID -> b.append("background-color:").append(rgba(searchBg, 100))
                .append(";backdrop-filter:none;-webkit-backdrop-filter:none;")
            SEARCH_OUTLINE -> b.append("background-color:transparent;backdrop-filter:none;")
                .append("-webkit-backdrop-filter:none;box-shadow:none;")
            SEARCH_MINIMAL -> b.append("background-color:").append(rgba(searchBg, c.searchOpacity))
                .append(";backdrop-filter:none;-webkit-backdrop-filter:none;box-shadow:none;")
            else -> b.append("background-color:").append(rgba(searchBg, c.searchOpacity)).append(";")
        }
        if (c.searchStyle == SEARCH_MINIMAL) {
            b.append("border:none}")
        } else {
            b.append("border:").append(c.searchBorderWidth.coerceIn(0, 6)).append("px solid ")
                .append(if (dark) "rgba(255,255,255,.25)" else "rgba(0,0,0,.12)").append("}")
        }
        when (c.searchEffect) {
            EFFECT_NONE -> b.append(".search{box-shadow:none;backdrop-filter:none;-webkit-backdrop-filter:none}")
            EFFECT_GLOW -> b.append(".search{box-shadow:0 0 18px rgba(245,154,35,.55),0 4px 24px rgba(0,0,0,.12)}")
            EFFECT_FROSTED -> if (c.searchStyle == SEARCH_FROSTED) {
                b.append(".search{-webkit-backdrop-filter:blur(18px) saturate(160%);backdrop-filter:blur(18px) saturate(160%)}")
            }
        }
        when (c.searchPosition) {
            POS_MIDDLE -> b.append("#searchBox{display:block;margin-top:12vh}")
            POS_BOTTOM -> b.append("#searchBox{display:block;margin-top:34vh}")
        }

        // favorites
        b.append(".box img,.addIcon{width:").append(c.favWidth.coerceIn(24, 120))
            .append("px;height:").append(c.favHeight.coerceIn(24, 120))
            .append("px;max-height:").append(c.favHeight.coerceIn(24, 120))
            .append("px;border-radius:").append(c.favRadius.coerceIn(0, 60)).append("px;")
            .append("background:").append(hex(c.favIconBg)).append("}")
        when (c.favStyle) {
            FAV_FLAT -> b.append(".box img,.addIcon{box-shadow:none}")
            FAV_OUTLINE -> b.append(".box img,.addIcon{box-shadow:none;border:2px solid ")
                .append(if (dark) "rgba(255,255,255,.35)" else "rgba(0,0,0,.18)").append("}")
        }
        if (c.favNameColor != 0) {
            b.append(".name{color:").append(hex(c.favNameColor)).append("}")
        }
        if (c.hideAddIcon) {
            b.append(".box:last-child{display:none}")
        }

        // user CSS last so it can override everything above
        if (c.customCss.isNotBlank()) {
            b.append("\n").append(c.customCss)
        }
        return b.toString()
    }
}
