package studio.hypertext.curfew.ui

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Environment
import android.print.PrintManager
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import studio.hypertext.curfew.checkin.PlaceCodeImage
import studio.hypertext.curfew.checkin.PlaceCodePrinter
import studio.hypertext.curfew.checkin.PlaceDraft

/**
 * Writes the draft's code to the shared Photos library under Pictures/Curfew and returns true when
 * the image is complete. Android 10 and later need no storage permission for an app's own
 * MediaStore inserts. A partial write is deleted so Photos never shows a broken code.
 */
internal suspend fun savePlaceCodeToPhotos(
    context: Context,
    draft: PlaceDraft,
): Boolean =
    withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val values =
            ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "Curfew code - ${draft.enrollment.label}.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Curfew")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        val uri =
            resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@withContext false
        val bitmap = PlaceCodeImage.create(draft.payload)
        try {
            val written =
                resolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } == true
            if (!written) {
                resolver.delete(uri, null, null)
                return@withContext false
            }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            true
        } catch (failure: Exception) {
            resolver.delete(uri, null, null)
            throw failure
        } finally {
            bitmap.recycle()
        }
    }

/**
 * Hands the draft's code to Android's print service as one page. The printer adapter owns the
 * bitmap after a successful hand-off and recycles it when printing finishes.
 */
internal suspend fun printPlaceCode(
    context: Context,
    draft: PlaceDraft,
) {
    val bitmap = withContext(Dispatchers.Default) { PlaceCodeImage.create(draft.payload) }
    try {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as PrintManager
        printManager.print("Curfew code", PlaceCodePrinter(context, bitmap, draft.enrollment.label), null)
    } catch (failure: Exception) {
        bitmap.recycle()
        throw failure
    }
}
