package studio.hypertext.curfew.enforcement.judge

import android.content.Context
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/**
 * The model every phone can run when Gemini Nano is missing: SmolLM2 360M Instruct, quantized to
 * Q4_K_M, the same file Lovelace pins as its floor model. Curfew downloads it once and checks its
 * size and SHA-256 before it trusts it.
 */
object FloorModel {
    const val URL =
        "https://huggingface.co/bartowski/SmolLM2-360M-Instruct-GGUF/resolve/main/SmolLM2-360M-Instruct-Q4_K_M.gguf"
    const val SIZE_BYTES = 270_590_880L
    const val SHA256 = "2fa3f013dcdd7b99f9b237717fa0b12d75bbb89984cc1274be1471a465bac9c2"
    private const val FILE_NAME = "SmolLM2-360M-Instruct-Q4_K_M.gguf"

    /** Where the verified model lives. It is never backed up, because it can be fetched again. */
    fun file(context: Context): File = File(File(context.noBackupFilesDir, "models"), FILE_NAME)

    /** The model file when it is in place. Only a verified download is ever renamed to this path. */
    fun installed(context: Context): File? = file(context).takeIf { it.length() == SIZE_BYTES }
}

/**
 * Copies [source] into [target] through a temporary file, and keeps it only when it has
 * [expectedSize] bytes and the SHA-256 [expectedSha256]. A partial or wrong file never reaches
 * [target]. Returns true when [target] holds the verified file.
 */
internal fun installVerified(
    source: InputStream,
    target: File,
    expectedSize: Long,
    expectedSha256: String,
): Boolean {
    target.parentFile?.mkdirs()
    val partial = File(target.parentFile, target.name + ".part")
    val digest = MessageDigest.getInstance("SHA-256")
    var written = 0L
    partial.outputStream().use { output ->
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE * 8)
        while (true) {
            val read = source.read(buffer)
            if (read < 0) break
            written += read
            if (written > expectedSize) break
            digest.update(buffer, 0, read)
            output.write(buffer, 0, read)
        }
    }
    val hex = digest.digest().joinToString("") { "%02x".format(it) }
    if (written != expectedSize || hex != expectedSha256) {
        partial.delete()
        return false
    }
    return partial.renameTo(target)
}
