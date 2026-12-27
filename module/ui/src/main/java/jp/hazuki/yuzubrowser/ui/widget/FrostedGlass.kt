/*
 * Copyright (C) 2017-2021 Hazuki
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

package jp.hazuki.yuzubrowser.ui.widget

import android.graphics.Color
import android.os.Build
import android.graphics.Outline
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import androidx.annotation.ColorInt
import eightbitlab.com.blurview.BlurView

/**
 * Frosted-glass backdrop blur (bottom bar, bottom menu panel).
 *
 * Backed by Dimezis/BlurView: RenderEffect blur on Android 12+,
 * RenderScript blur below that. If blur setup fails for any reason the
 * view keeps the translucent [overlayColor] tint, so the surface still
 * reads as frosted glass instead of turning transparent or crashing.
 */
object FrostedGlass {

    const val DEFAULT_RADIUS = 20f

    /** Tint [color] down to a translucent frosted overlay. */
    @ColorInt
    fun translucent(@ColorInt color: Int, alpha: Int): Int =
        Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))

    /**
     * Start blurring [root] (the view hierarchy behind this surface)
     * under a translucent [overlayColor] tint.
     */
    fun setup(
        blurView: BlurView,
        root: ViewGroup,
        @ColorInt overlayColor: Int,
        radius: Float = DEFAULT_RADIUS,
        frameClearDrawable: Drawable? = null
    ) {
        // Fallback first: even if blur never starts, the tint remains.
        blurView.setOverlayColor(overlayColor)
        try {
            blurView.setupWith(root)
                .setFrameClearDrawable(frameClearDrawable)
                .setBlurRadius(radius)
                .setOverlayColor(overlayColor)
                .setBlurAutoUpdate(true)
        } catch (e: Exception) {
            // Keep the translucent tint as the frosted fallback.
        }
    }

    /** Update only the tint, e.g. on theme change. */
    fun setOverlayColor(blurView: BlurView, @ColorInt overlayColor: Int) {
        try {
            blurView.setOverlayColor(overlayColor)
        } catch (e: Exception) {
            blurView.setBackgroundColor(overlayColor)
        }
    }

    /** Clip to a panel shape with rounded top corners only. */
    fun roundTopCorners(view: View, cornerRadiusPx: Float) {
        view.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val path = Path().apply {
                        addRoundRect(
                            RectF(0f, 0f, v.width.toFloat(), v.height.toFloat() + cornerRadiusPx),
                            cornerRadiusPx, cornerRadiusPx, Path.Direction.CW
                        )
                    }
                    outline.setConvexPath(path)
                } else {
                    // Pre-Android 10: round all corners; the panel sits
                    // flush at the bottom so this is barely visible.
                    outline.setRoundRect(0, 0, v.width, v.height, cornerRadiusPx)
                }
            }
        }
        view.clipToOutline = true
    }
}
