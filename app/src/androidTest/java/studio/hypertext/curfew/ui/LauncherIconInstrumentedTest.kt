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
import kotlin.math.hypot

/**
 * Checks the packaged launcher and status bar icons, which show a square window with a white sash over the sea.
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
        assertEquals("The setting sun", Color.rgb(255, 251, 240), foreground.getPixel(54, 64))
        assertEquals("The sea", Color.rgb(36, 51, 91), foreground.getPixel(40, 72))
        val sky = foreground.getPixel(54, 36)
        assertTrue("The sky is blue at the top", Color.blue(sky) > Color.red(sky) + 80)
        val dusk = foreground.getPixel(38, 63)
        assertTrue("The sky is orange above the sea", Color.red(dusk) > Color.blue(dusk) + 80)
        val bar = foreground.getPixel(40, 52)
        assertTrue("The white sash crosses the window", minOf(Color.red(bar), Color.green(bar), Color.blue(bar)) > 220)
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

    @Test fun wallIsIvoryFromEdgeToEdge() {
        val icon = context.getDrawable(R.mipmap.ic_launcher) as AdaptiveIconDrawable
        val background = render(icon.background)
        assertEquals(Color.rgb(252, 249, 244), background.getPixel(0, 0))
        assertEquals(Color.rgb(239, 233, 223), background.getPixel(107, 107))
    }

    @Test fun themedIconKeepsTheWindowReadableInOneColor() {
        val icon = context.getDrawable(R.mipmap.ic_launcher) as AdaptiveIconDrawable
        val themed = render(requireNotNull(icon.monochrome))
        assertEquals("Both icons are the same size", visibleBounds(render(icon.foreground)), visibleBounds(themed))
        assertEquals("The sky is open", 0, Color.alpha(themed.getPixel(54, 44)))
        assertEquals("The sun is solid", 255, Color.alpha(themed.getPixel(54, 64)))
        assertEquals("The sea is solid", 255, Color.alpha(themed.getPixel(40, 72)))
    }

    @Test fun statusBarIconIsAnOutlineAndNotABlock() {
        val glyph = render(requireNotNull(context.getDrawable(R.drawable.ic_notification)))
        // The 24dp drawing fills the 108px canvas, so one of its units is 4.5 pixels.
        assertEquals("The frame is solid", 255, Color.alpha(glyph.getPixel(13, 60)))
        assertEquals("The sky is open", 0, Color.alpha(glyph.getPixel(28, 36)))
        assertEquals("The sun is solid", 255, Color.alpha(glyph.getPixel(54, 31)))
        assertEquals("The sea is solid", 255, Color.alpha(glyph.getPixel(54, 88)))
        assertEquals("Nothing fills the corners", 0, Color.alpha(glyph.getPixel(1, 1)))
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
    }
}
