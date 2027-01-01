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
 * Checks the packaged launcher and status bar icons, which show the sun on the horizon.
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

    @Test fun sunsetKeepsTheMacColors() {
        val icon = context.getDrawable(R.mipmap.ic_launcher) as AdaptiveIconDrawable
        val background = render(icon.background)
        val foreground = render(icon.foreground)
        assertEquals("The sun", Color.rgb(255, 227, 146), foreground.getPixel(54, 64))
        assertEquals("The inner band", Color.rgb(243, 146, 71), foreground.getPixel(54, 54))
        assertEquals("The middle band", Color.rgb(202, 108, 123), foreground.getPixel(54, 43))
        assertEquals("The outer band", Color.rgb(137, 81, 147), foreground.getPixel(54, 33))
        assertEquals("The far sky belongs to the background", 0, Color.alpha(foreground.getPixel(10, 20)))
        assertEquals("The far sky", Color.rgb(76, 60, 140), background.getPixel(0, 0))
        assertEquals("The far sky is one color", background.getPixel(0, 0), background.getPixel(107, 107))
    }

    @Test fun groundReachesEveryEdgeAndNoMaskCutsTheSun() {
        val icon = context.getDrawable(R.mipmap.ic_launcher) as AdaptiveIconDrawable
        val foreground = render(icon.foreground)
        val ground = Color.rgb(28, 22, 64)
        for (x in listOf(0, 54, 107)) {
            assertEquals("The ground at the line", ground, foreground.getPixel(x, 70))
            assertEquals("The ground at the bottom", ground, foreground.getPixel(x, 107))
        }
        val sun = Color.rgb(255, 227, 146)
        for (y in 0 until 108) {
            for (x in 0 until 108) {
                if (foreground.getPixel(x, y) == sun) {
                    val fromCenter = hypot(x + .5f - 54f, y + .5f - 54f)
                    assertTrue("A launcher mask would cut the sun at $x, $y", fromCenter <= SAFE_RADIUS)
                }
            }
        }
    }

    @Test fun themedIconKeepsTheSunReadableInOneColor() {
        val icon = context.getDrawable(R.mipmap.ic_launcher) as AdaptiveIconDrawable
        val themed = render(requireNotNull(icon.monochrome))
        assertEquals("The band of sky is open", 0, Color.alpha(themed.getPixel(54, 50)))
        assertEquals("The sun is solid", 255, Color.alpha(themed.getPixel(54, 64)))
        assertEquals("The ground is solid", 255, Color.alpha(themed.getPixel(40, 72)))
        assertEquals("The far sky is solid", 255, Color.alpha(themed.getPixel(54, 20)))
    }

    @Test fun statusBarIconIsASunOverALineAndNotABlock() {
        val glyph = render(requireNotNull(context.getDrawable(R.drawable.ic_notification)))
        // The 24dp drawing fills the 108px canvas, so one of its units is 4.5 pixels.
        assertEquals("The sun is solid", 255, Color.alpha(glyph.getPixel(54, 50)))
        assertEquals("The line is solid", 255, Color.alpha(glyph.getPixel(54, 75)))
        assertEquals("A gap keeps them apart", 0, Color.alpha(glyph.getPixel(54, 67)))
        assertEquals("Nothing fills the corners", 0, Color.alpha(glyph.getPixel(1, 1)))
    }

    private companion object {
        /** Radius of the circle that every launcher shows, in the icon's 108 units. */
        const val SAFE_RADIUS = 33f
    }
}
