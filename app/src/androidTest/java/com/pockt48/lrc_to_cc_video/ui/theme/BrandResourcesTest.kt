package com.pockt48.lrc_to_cc_video.ui.theme

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.TypedValue
import android.view.ContextThemeWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BrandResourcesTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun launcherUsesBrandLabelAndAdaptiveLayers() {
        assertEquals("幕刻", context.applicationInfo.loadLabel(context.packageManager).toString())
        for (resId in listOf(R.mipmap.ic_launcher, R.mipmap.ic_launcher_round)) {
            val icon = requireNotNull(context.getDrawable(resId)) as AdaptiveIconDrawable
            assertEquals(context.getColor(R.color.muke_graphite), colorAt(icon.background, 0, 0))
            assertEquals(context.getColor(R.color.muke_lime), colorAt(icon.foreground, 35, 45))
            assertEquals(Color.TRANSPARENT, colorAt(icon.foreground, 0, 0))
            if (Build.VERSION.SDK_INT >= 33) {
                val monochrome = requireNotNull(icon.monochrome)
                assertEquals(Color.WHITE, colorAt(monochrome, 35, 45))
                assertEquals(Color.TRANSPARENT, colorAt(monochrome, 0, 0))
            }
        }
    }

    @Test
    fun launchThemeSelectsArtworkForRunningAndroidVersion() {
        val theme = ContextThemeWrapper(context, R.style.Theme_LrcToCcVideo_Launch).theme
        val value = TypedValue()
        if (Build.VERSION.SDK_INT >= 31) {
            assertTrue(theme.resolveAttribute(android.R.attr.windowSplashScreenAnimatedIcon, value, true))
            assertEquals(R.drawable.ic_muke_splash, value.resourceId)
            assertTrue(theme.resolveAttribute(android.R.attr.windowSplashScreenBackground, value, true))
            assertEquals(context.getColor(R.color.muke_graphite), value.data)
        } else {
            assertTrue(theme.resolveAttribute(android.R.attr.windowBackground, value, true))
            assertEquals(R.drawable.muke_launch_window, value.resourceId)
        }
    }

    private fun colorAt(drawable: Drawable, x: Int, y: Int): Int {
        val bitmap = Bitmap.createBitmap(108, 108, Bitmap.Config.ARGB_8888)
        try {
            drawable.setBounds(0, 0, bitmap.width, bitmap.height)
            drawable.draw(Canvas(bitmap))
            return bitmap.getPixel(x, y)
        } finally {
            bitmap.recycle()
        }
    }
}
