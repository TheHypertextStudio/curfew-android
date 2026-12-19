package studio.hypertext.curfew.checkin

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.pdf.PrintedPdfDocument
import android.text.TextPaint
import android.text.TextUtils
import androidx.annotation.FontRes
import androidx.core.content.res.ResourcesCompat
import studio.hypertext.curfew.R
import java.io.FileOutputStream

/** Warm amber of the rising sun in Curfew's horizon mark, matching `CurfewHorizonMark`. */
private const val SUN_COLOR = 0xFFE98243.toInt()

/** Curfew's warm ink (the light theme's onSurface) for the mark's horizon and page text. */
private const val INK_COLOR = 0xFF29221F.toInt()

/** Softer warm ink (the light theme's onSurfaceVariant) for the instruction line. */
private const val INK_SOFT_COLOR = 0xFF65574F.toInt()

/** Height of the horizon mark in PDF points. The mark's 48x36 viewport keeps its 4:3 shape. */
private const val MARK_HEIGHT = 21f

/** Wordmark size in PDF points, sized to sit beside the mark as one small lockup. */
private const val WORDMARK_SIZE = 20f

/** Gap between the mark and the wordmark in PDF points. */
private const val LOCKUP_GAP = 8f

/** Preferred size of the place name in PDF points before it shrinks to fit the width. */
private const val PLACE_NAME_SIZE = 40f

/** Smallest place name size in PDF points. Longer names are ellipsized at this size. */
private const val PLACE_NAME_MIN_SIZE = 22f

/** Instruction line size in PDF points. */
private const val INSTRUCTION_SIZE = 14f

/** Horizontal inset of the code from the content edge, so it never runs into the printer margin. */
private const val SIDE_INSET = 56f

/** Space between the brand lockup and the place name. */
private const val BRAND_GAP = 44f

/** Space between the place name and the code. The code image carries its own quiet zone. */
private const val NAME_GAP = 14f

/** Space between the code and the instruction line. */
private const val INSTRUCTION_GAP = 14f

/** Smallest printable code edge in PDF points that phone cameras still read from across a room. */
private const val MIN_CODE_SIZE = 100f

/** The one instruction printed under the code. */
private const val INSTRUCTION = "Scan this when Sunrise rings to turn it off."

/**
 * Prints one A4-style page that holds a place's check-in code: the Curfew lockup, the place
 * name, the code itself as large as the paper allows, and one line saying when to scan it.
 * The code stays pure black on white so it scans reliably; only the mark uses brand color.
 */
class PlaceCodePrinter(
    private val context: Context,
    private val bitmap: Bitmap,
    private val placeName: String,
) : PrintDocumentAdapter() {
    private var attributes = PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build()

    /** Reports a single-page document for every layout the print system asks for. */
    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal,
        callback: LayoutResultCallback,
        extras: Bundle?,
    ) {
        if (cancellationSignal.isCanceled) {
            callback.onLayoutCancelled()
            return
        }
        attributes = newAttributes
        callback
            .onLayoutFinished(
                PrintDocumentInfo
                    .Builder("curfew-check-in.pdf")
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(1)
                    .build(),
                newAttributes != oldAttributes,
            )
    }

    /** Writes the page into [destination], or reports cancellation or failure to the print system. */
    override fun onWrite(
        pages: Array<out PageRange>,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal,
        callback: WriteResultCallback,
    ) {
        if (cancellationSignal.isCanceled) {
            callback.onWriteCancelled()
            return
        }
        try {
            val written =
                FileOutputStream(destination.fileDescriptor).use { renderPage(attributes, it, cancellationSignal) }
            if (written) callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES)) else callback.onWriteCancelled()
        } catch (
            _: Exception,
        ) {
            callback.onWriteFailed("Couldn’t prepare this page. Try saving the code as an image.")
        }
    }

    /**
     * Renders the one-page PDF for [attributes] into [destination]. Returns false when the job was
     * cancelled before writing, and throws [IllegalArgumentException] when the paper is too small
     * for a scannable code.
     */
    internal fun renderPage(
        attributes: PrintAttributes,
        destination: java.io.OutputStream,
        cancellationSignal: CancellationSignal,
    ): Boolean {
        val document = PrintedPdfDocument(context, attributes)
        try {
            val area = RectF(document.pageContentRect)
            val namePaint = textPaint(R.font.calistoga_regular, Typeface.BOLD, INK_COLOR, PLACE_NAME_SIZE)
            val name = fitPlaceName(namePaint, area.width() - 2 * SIDE_INSET)
            val instructionPaint = textPaint(R.font.hanken_grotesk, Typeface.NORMAL, INK_SOFT_COLOR, INSTRUCTION_SIZE)
            val fixedHeight =
                MARK_HEIGHT + BRAND_GAP + lineHeight(namePaint) + NAME_GAP + INSTRUCTION_GAP +
                    lineHeight(instructionPaint)
            val codeSize = minOf(area.width() - 2 * SIDE_INSET, area.height() - fixedHeight)
            require(codeSize >= MIN_CODE_SIZE) { "Choose larger paper or save the code as an image." }
            val page = document.startPage(0)
            try {
                val canvas = page.canvas
                canvas.drawColor(Color.WHITE)
                var y = area.top + (area.height() - fixedHeight - codeSize) / 2f
                drawLockup(canvas, area.centerX(), y)
                y += MARK_HEIGHT + BRAND_GAP
                y = drawCentered(canvas, name, namePaint, area.centerX(), y) + NAME_GAP
                val codeLeft = area.centerX() - codeSize / 2f
                // Nearest-neighbour scaling keeps module edges sharp at print resolution.
                canvas.drawBitmap(bitmap, null, RectF(codeLeft, y, codeLeft + codeSize, y + codeSize), Paint())
                y += codeSize + INSTRUCTION_GAP
                drawCentered(canvas, INSTRUCTION, instructionPaint, area.centerX(), y)
            } finally {
                document.finishPage(page)
            }
            if (cancellationSignal.isCanceled) return false
            document.writeTo(destination)
            return true
        } finally {
            document.close()
        }
    }

    /** Releases the code image once the print system is done with this adapter. */
    override fun onFinish() {
        bitmap.recycle()
    }

    /** Builds a text paint in a bundled font, falling back to the platform sans when it can't load. */
    private fun textPaint(
        @FontRes font: Int,
        fallbackStyle: Int,
        color: Int,
        size: Float,
    ) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface =
            runCatching { ResourcesCompat.getFont(context, font) }.getOrNull()
                ?: Typeface.create(Typeface.SANS_SERIF, fallbackStyle)
        this.color = color
        textSize = size
        textAlign = Paint.Align.CENTER
    }

    /** Shrinks [paint] until the place name fits [width], then ellipsizes whatever still overflows. */
    private fun fitPlaceName(
        paint: TextPaint,
        width: Float,
    ): String {
        val name = placeName.trim().ifEmpty { "Check-in spot" }
        while (paint.measureText(name) > width && paint.textSize > PLACE_NAME_MIN_SIZE) {
            paint.textSize = maxOf(PLACE_NAME_MIN_SIZE, paint.textSize - 2f)
        }
        return TextUtils.ellipsize(name, paint, width, TextUtils.TruncateAt.END).toString()
    }

    /** Draws the horizon mark and the Calistoga wordmark as one lockup centered on [centerX]. */
    private fun drawLockup(
        canvas: Canvas,
        centerX: Float,
        top: Float,
    ) {
        val markWidth = MARK_HEIGHT * HORIZON_VIEWPORT_WIDTH / HORIZON_VIEWPORT_HEIGHT
        val wordPaint = textPaint(R.font.calistoga_regular, Typeface.BOLD, INK_COLOR, WORDMARK_SIZE)
        wordPaint.textAlign = Paint.Align.LEFT
        val wordWidth = wordPaint.measureText("Curfew")
        val left = centerX - (markWidth + LOCKUP_GAP + wordWidth) / 2f
        drawHorizonMark(canvas, left, top, MARK_HEIGHT / HORIZON_VIEWPORT_HEIGHT)
        // Sit the wordmark's baseline on the horizon bar so the two read as one shape.
        val baseline = top + (HORIZON_BAR_TOP + HORIZON_BAR_HEIGHT) * MARK_HEIGHT / HORIZON_VIEWPORT_HEIGHT
        canvas.drawText("Curfew", left + markWidth + LOCKUP_GAP, baseline, wordPaint)
    }

    /** Draws [text] centered on [centerX] with its line box starting at [top]; returns the line's bottom. */
    private fun drawCentered(
        canvas: Canvas,
        text: String,
        paint: TextPaint,
        centerX: Float,
        top: Float,
    ): Float {
        canvas.drawText(text, centerX, top - paint.fontMetrics.ascent, paint)
        return top + lineHeight(paint)
    }

    /** Height of one line of [paint] from ascent to descent. */
    private fun lineHeight(paint: Paint) = paint.fontMetrics.descent - paint.fontMetrics.ascent
}

/** Logical width of the horizon mark viewport, shared with `CurfewHorizonMark`. */
private const val HORIZON_VIEWPORT_WIDTH = 48f

/** Logical height of the horizon mark viewport, shared with `CurfewHorizonMark`. */
private const val HORIZON_VIEWPORT_HEIGHT = 36f

/** Top of the horizon bar inside the mark viewport. */
private const val HORIZON_BAR_TOP = 29f

/** Thickness of the horizon bar inside the mark viewport. */
private const val HORIZON_BAR_HEIGHT = 5f

/**
 * Draws Curfew's horizon mark (an amber half sun resting on an ink horizon) with its viewport's
 * top-left corner at ([left], [top]) and [scale] points per viewport unit. The geometry mirrors
 * `CurfewHorizonMark` in Compose.
 */
private fun drawHorizonMark(
    canvas: Canvas,
    left: Float,
    top: Float,
    scale: Float,
) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = SUN_COLOR }
    canvas.drawArc(
        RectF(left + 7f * scale, top + 6f * scale, left + 41f * scale, top + 40f * scale),
        180f,
        180f,
        true,
        paint,
    )
    paint.color = INK_COLOR
    canvas.drawRect(
        left + 2f * scale,
        top + HORIZON_BAR_TOP * scale,
        left + 46f * scale,
        top + (HORIZON_BAR_TOP + HORIZON_BAR_HEIGHT) * scale,
        paint,
    )
}
