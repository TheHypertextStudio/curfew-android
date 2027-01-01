package studio.hypertext.curfew.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.hypertext.curfew.R
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Checks the packaged launcher and status bar icons, which show an arched window in front of a sunset.
 * Colors and positions come from the Mac app's icon. docs/ANDROID_ICON.md lists them.
 */
class LauncherIconInstrumentedTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun render(drawable: android.graphics.drawable.Drawable): Bitmap =
        Bitmap.createBitmap(108, 108, Bitmap.Config.ARGB_8888).also {
            drawable.setBounds(0, 0, 108, 108)
            drawable.draw(Canvas(it))
        }

    @Test fun renderLauncherMaskReview() {
        val icon = context.getDrawable(R.mipmap.ic_launcher) as AdaptiveIconDrawable
        val sheet = Bitmap.createBitmap(960, 620, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(Color.rgb(250, 247, 240))
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        val labels = listOf("Circle", "Squircle", "Rounded square", "Teardrop")
        for (index in 0..7) {
            val column = index % 4
            val themed = index >= 4
            val left = 40f + column * 235f
            val top = if (themed) 346f else 56f
            val path = launcherMaskPath(column, left, top)
            canvas.save()
            canvas.clipPath(path)
            canvas.translate(left - 45f, top - 45f)
            canvas.scale(2.5f, 2.5f)
            drawIconLayers(canvas, icon, themed)
            canvas.restore()
            paint.color = Color.rgb(43, 36, 31)
            paint.textSize = 20f
            paint.textAlign = android.graphics.Paint.Align.CENTER
            canvas
                .drawText(
                    if (themed) "${labels[column]} · themed" else labels[column],
                    left + 90f,
                    if (themed) 572f else 282f,
                    paint,
                )
        }
        context.openFileOutput("launcher-icon-review.png", Context.MODE_PRIVATE).use {
            sheet.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun launcherMaskPath(
        column: Int,
        left: Float,
        top: Float,
    ): Path {
        val rect = RectF(left, top, left + 180f, top + 180f)
        val path = Path()
        if (column == 0) {
            path.addOval(rect, Path.Direction.CW)
        } else if (column == 1) {
            path.moveTo(left + 90f, top)
            path.cubicTo(left + 170f, top, left + 180f, top + 10f, left + 180f, top + 90f)
            path.cubicTo(left + 180f, top + 170f, left + 170f, top + 180f, left + 90f, top + 180f)
            path.cubicTo(left + 10f, top + 180f, left, top + 170f, left, top + 90f)
            path.cubicTo(left, top + 10f, left + 10f, top, left + 90f, top)
            path.close()
        } else if (column == 2) {
            path.addRoundRect(rect, 36f, 36f, Path.Direction.CW)
        } else {
            path.moveTo(left + 90f, top)
            path.cubicTo(left + 140f, top, left + 180f, top + 40f, left + 180f, top + 90f)
            path.lineTo(left + 180f, top + 180f)
            path.lineTo(left + 90f, top + 180f)
            path.cubicTo(left + 40f, top + 180f, left, top + 140f, left, top + 90f)
            path.cubicTo(left, top + 40f, left + 40f, top, left + 90f, top)
            path.close()
        }
        return path
    }

    private fun drawIconLayers(
        canvas: Canvas,
        icon: AdaptiveIconDrawable,
        themed: Boolean,
    ) {
        if (themed) {
            canvas.drawColor(Color.rgb(225, 221, 245))
            val mono = requireNotNull(icon.monochrome)
            mono.setTint(Color.rgb(68, 48, 96))
            mono.setBounds(0, 0, 108, 108)
            mono.draw(canvas)
        } else {
            icon.background.setBounds(0, 0, 108, 108)
            icon.background.draw(canvas)
            icon.foreground.setBounds(0, 0, 108, 108)
            icon.foreground.draw(canvas)
        }
    }

    @Test fun windowKeepsTheMacColorsInsideEveryLauncherMask() {
        val icon = context.getDrawable(R.mipmap.ic_launcher) as AdaptiveIconDrawable
        val foreground = render(icon.foreground)
        assertNear("The setting sun", Color.rgb(255, 228, 174), foreground.getPixel(54, 64))
        assertNear("The night at the top of the sky", Color.rgb(74, 42, 101), foreground.getPixel(54, 32))
        assertNear("The sunset beside the sun", Color.rgb(247, 154, 103), foreground.getPixel(38, 63))
        assertNear("The sea", Color.rgb(62, 30, 74), foreground.getPixel(40, 74))
        assertEquals("The arch leaves the wall clear beside its top", 0, Color.alpha(foreground.getPixel(34, 32)))
        assertEquals("The wall belongs to the background", 0, Color.alpha(foreground.getPixel(24, 54)))
        val bounds = visibleBounds(foreground)
        assertEquals("The window is centered", 54f, bounds.centerX(), 1f)
        for (y in 0 until 108) {
            for (x in 0 until 108) {
                if (Color.alpha(foreground.getPixel(x, y)) > 0) {
                    val fromCenter = hypot(x + .5f - 54f, y + .5f - 54f)
                    assertTrue("A launcher mask would cut the window at $x, $y", fromCenter <= SAFE_RADIUS + .5f)
                }
            }
        }
    }

    @Test fun wallIsOrangeFromEdgeToEdge() {
        val icon = context.getDrawable(R.mipmap.ic_launcher) as AdaptiveIconDrawable
        val background = render(icon.background)
        assertNear("The top of the wall", Color.rgb(255, 163, 92), background.getPixel(0, 0))
        assertNear("The bottom of the wall", Color.rgb(232, 102, 47), background.getPixel(107, 107))
    }

    @Test fun themedIconKeepsTheWindowReadableInOneColor() {
        val icon = context.getDrawable(R.mipmap.ic_launcher) as AdaptiveIconDrawable
        val themed = render(requireNotNull(icon.monochrome))
        assertEquals("The wall is open", 0, Color.alpha(themed.getPixel(24, 54)))
        assertEquals("The sky is solid", 255, Color.alpha(themed.getPixel(54, 44)))
        assertEquals("The sun is open", 0, Color.alpha(themed.getPixel(54, 63)))
        assertEquals("The sea is solid", 255, Color.alpha(themed.getPixel(54, 72)))
        val horizon = Color.alpha(themed.getPixel(38, 66))
        assertTrue("A gap at the horizon keeps the sky and sea apart", horizon < 128)
    }

    @Test fun statusBarIconIsAnOutlineAndNotABlock() {
        val glyph = render(requireNotNull(context.getDrawable(R.drawable.ic_notification)))
        // The 24dp drawing fills the 108px canvas, so one of its units is 4.5 pixels.
        assertEquals("The frame is solid", 255, Color.alpha(glyph.getPixel(18, 60)))
        assertEquals("The sky is open", 0, Color.alpha(glyph.getPixel(28, 60)))
        assertEquals("The sun is solid", 255, Color.alpha(glyph.getPixel(54, 49)))
        assertEquals("The sea is solid", 255, Color.alpha(glyph.getPixel(54, 88)))
        assertEquals("Nothing fills the corners", 0, Color.alpha(glyph.getPixel(1, 1)))
    }

    /** Gradients round a little differently on each Android version, so a few steps of difference pass. */
    private fun assertNear(
        what: String,
        expected: Int,
        actual: Int,
    ) {
        val difference =
            maxOf(
                abs(Color.red(expected) - Color.red(actual)),
                abs(Color.green(expected) - Color.green(actual)),
                abs(Color.blue(expected) - Color.blue(actual)),
                abs(Color.alpha(expected) - Color.alpha(actual)),
            )
        assertTrue("$what is ${Integer.toHexString(actual)}", difference <= COLOR_TOLERANCE)
    }

    private fun visibleBounds(bitmap: Bitmap): RectF {
        val bounds = RectF(108f, 108f, 0f, 0f)
        for (y in 0 until 108) {
            for (x in 0 until 108) {
                if (Color.alpha(bitmap.getPixel(x, y)) > 0) {
                    bounds.left = minOf(bounds.left, x.toFloat())
                    bounds.top = minOf(bounds.top, y.toFloat())
                    bounds.right = maxOf(bounds.right, x + 1f)
                    bounds.bottom = maxOf(bounds.bottom, y + 1f)
                }
            }
        }
        return bounds
    }

    private companion object {
        /** Radius of the circle that every launcher shows, in the icon's 108 units. */
        const val SAFE_RADIUS = 33f

        /** Largest difference allowed in one color channel, out of 255. */
        const val COLOR_TOLERANCE = 8
    }
}
