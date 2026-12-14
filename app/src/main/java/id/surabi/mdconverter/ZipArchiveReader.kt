package id.surabi.mdconverter

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * ZIP converter modeled after MarkItDown's archive traversal: each supported entry
 * is dispatched back through the normal conversion pipeline and emitted as Markdown.
 * Untrusted entry paths are never extracted to disk.
 */
internal object ZipArchiveReader {
    private const val MAX_ENTRIES = 100
    private const val MAX_ENTRY_BYTES = 16L * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 64L * 1024 * 1024
    private const val MAX_SKIPPED_ENTRY_BYTES = 32L * 1024 * 1024

    fun convert(
        bytes: ByteArray,
        warnings: MutableList<String>,
        convertEntry: (String, ByteArray) -> ConversionResult
    ): String {
        val sections = mutableListOf<String>()
        var totalBytes = 0L
        var entries = 0
        var skipped = 0
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) {
                    zip.closeEntry()
                    continue
                }
                entries++
                require(entries <= MAX_ENTRIES) {
                    "ZIP berisi lebih dari $MAX_ENTRIES file. Arsip dihentikan untuk menjaga keamanan."
                }
                val displayName = entry.name.replace('\\', '/').trimStart('/')
                val extension = displayName.substringAfterLast('.', "").lowercase(Locale.ROOT)
                val supported = extension in SupportedFormats.supportedTypes && extension != "zip"
                val output = if (supported) ByteArrayOutputStream() else null
                var entryBytes = 0L
                val buffer = ByteArray(8192)
                while (true) {
                    val count = zip.read(buffer)
                    if (count < 0) break
                    entryBytes += count
                    totalBytes += count
                    require(entryBytes <= if (supported) MAX_ENTRY_BYTES else MAX_SKIPPED_ENTRY_BYTES) {
                        "Entri ZIP terlalu besar: $displayName"
                    }
                    require(totalBytes <= MAX_TOTAL_BYTES) {
                        "Total data hasil dekompresi ZIP melebihi 64 MB."
                    }
                    output?.write(buffer, 0, count)
                }
                if (supported) {
                    try {
                        val converted = convertEntry(displayName, output!!.toByteArray())
                        val body = converted.markdown.substringAfter("\n\n", converted.markdown)
                        sections += "### ${escapeHeading(displayName)}\n\n$body"
                        converted.warnings.forEach { warnings += "$displayName: $it" }
                    } catch (error: java.util.concurrent.CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        warnings += "Entri $displayName dilewati: ${error.message ?: "konversi gagal"}."
                        skipped++
                    }
                } else {
                    skipped++
                }
                zip.closeEntry()
            }
        }
        require(sections.isNotEmpty()) {
            "Arsip ZIP tidak berisi file yang didukung atau tidak ada konten yang berhasil diekstrak."
        }
        if (skipped > 0) {
            warnings += "$skipped entri ZIP dilewati karena format tidak didukung atau gagal dikonversi."
        }
        return sections.joinToString("\n\n---\n\n")
    }

    private fun escapeHeading(value: String): String = value
        .replace("\\", "\\\\")
        .replace("#", "\\#")
        .replace("[", "\\[")
        .replace("]", "\\]")
}
