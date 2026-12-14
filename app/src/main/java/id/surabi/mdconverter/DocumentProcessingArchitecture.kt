package id.surabi.mdconverter

import android.content.Context
import android.net.Uri
import java.util.Locale

data class DocumentInput(
    val sourceFilename: String,
    val mimeType: String? = null,
    val sizeBytes: Long? = null,
    val signature: ByteArray = byteArrayOf(),
    val context: Context? = null,
    val uri: Uri? = null
) {
    val extension: String get() = sourceFilename.substringAfterLast('.', "").lowercase(Locale.ROOT)
}

data class DocumentMetadata(val sourceFilename: String, val sourceFormat: String, val mimeType: String?, val sizeBytes: Long?)
enum class ProcessingStatus { SUCCESS, PARTIAL, FAILED }
data class DocumentResult(
    val documentId: String, val title: String, val sourceFilename: String, val sourceFormat: String,
    val markdownContent: String, val metadata: Map<String, String>, val processingStatus: ProcessingStatus,
    val conversionWarnings: List<String>, val processingDurationMs: Long
)
data class ExtractedDocument(
    val markdown: String, val metadata: Map<String, String> = emptyMap(),
    val warnings: List<String> = emptyList(), val partial: Boolean = false
)

interface DocumentConverter {
    val id: String
    val priority: Int get() = 100
    fun accepts(input: DocumentInput, detectedFormat: String): Boolean
    fun convert(input: DocumentInput, metadata: DocumentMetadata): ExtractedDocument
}

class UnsupportedDocumentFormatException(format: String) : IllegalArgumentException("Format dokumen tidak didukung: " + format)
class DocumentFormatMismatchException(message: String) : IllegalArgumentException(message)
class DocumentConversionException(format: String, failures: List<String>) :
    IllegalStateException("Semua converter untuk format .$format gagal: " + failures.joinToString(" | "))

object DocumentFormatDetector {
    private val mimeFormats = mapOf(
        "application/pdf" to "pdf",
        "application/zip" to "zip", "application/x-zip-compressed" to "zip",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to "docx",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" to "xlsx",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation" to "pptx",
        "application/epub+zip" to "epub", "text/html" to "html", "text/csv" to "csv",
        "application/json" to "json", "application/xml" to "xml", "text/xml" to "xml",
        "text/plain" to "txt", "text/markdown" to "md", "text/tab-separated-values" to "tsv",
        "application/rtf" to "rtf", "text/rtf" to "rtf", "application/x-ipynb+json" to "ipynb",
        "application/yaml" to "yaml", "text/yaml" to "yaml",
        "image/jpeg" to "jpg", "image/png" to "png", "image/gif" to "gif", "image/webp" to "webp",
        "image/bmp" to "bmp", "image/tiff" to "tiff",
        "audio/mpeg" to "mp3", "audio/wav" to "wav", "audio/x-wav" to "wav",
        "audio/ogg" to "ogg", "audio/flac" to "flac", "video/mp4" to "mp4",
        "video/webm" to "webm", "video/x-matroska" to "mkv"
    )
    private val knownExtensions = SupportedFormats.supportedTypes + setOf(
        "pdf", "docx", "doc", "xlsx", "xls", "pptx", "ppt", "html", "htm", "csv",
        "json", "xml", "txt", "md", "zip", "epub", "png", "jpg", "jpeg", "gif",
        "webp", "bmp", "tif", "tiff", "mp3", "wav", "ogg", "flac", "mp4", "mkv"
    )

    fun detect(input: DocumentInput): String {
        val signatureFormat = detectSignature(input.signature)
        val extension = input.extension.takeIf { it in knownExtensions }
        val mime = input.mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)
        val mimeFormat = mimeFormats[mime]
        if (signatureFormat != null) {
            val compatible = when (signatureFormat) {
                "zip-container" -> extension in setOf("docx", "xlsx", "pptx", "epub", "zip", "odt", "ods", "odp")
                "jpeg" -> extension in setOf("jpg", "jpeg")
                else -> extension == signatureFormat
            }
            if (extension != null && !compatible) throw DocumentFormatMismatchException(
                "Ekstensi ." + extension + " tidak cocok dengan signature konten (" + signatureFormat + ")."
            )
            val mimeMatchesSignature = when (signatureFormat) {
                "jpeg" -> mimeFormat == "jpg"
                "zip-container" -> true
                else -> mimeFormat == signatureFormat || mimeFormat == "txt"
            }
            if (mimeFormat != null && !mimeMatchesSignature) {
                throw DocumentFormatMismatchException("MIME type " + mime + " bertentangan dengan signature konten (" + signatureFormat + ").")
            }
            return if (signatureFormat == "zip-container") extension ?: "zip" else signatureFormat
        }
        if (extension != null) {
            val mimeCompatible = when (mimeFormat) {
                "html" -> extension in setOf("html", "htm", "xhtml", "mhtml")
                "txt" -> extension in setOf("txt", "log", "srt", "vtt", "ass", "ssa", "lrc", "m3u", "pls", "md", "markdown", "mdx")
                "md" -> extension in setOf("md", "markdown", "mdx")
                "json" -> extension in setOf("json", "jsonc", "jsonl", "ndjson")
                "csv" -> extension in setOf("csv", "tsv")
                "xml" -> extension in setOf("xml", "svg")
                "jpg" -> extension in setOf("jpg", "jpeg")
                "tiff" -> extension in setOf("tif", "tiff")
                "yaml" -> extension in setOf("yaml", "yml")
                else -> mimeFormat == extension
            }
            if (mimeFormat != null && mimeFormat != "txt" && !mimeCompatible) throw DocumentFormatMismatchException(
                "Ekstensi ." + extension + " bertentangan dengan MIME type " + mime + "."
            )
            return extension
        }
        if (mimeFormat != null) return mimeFormat
        throw UnsupportedDocumentFormatException(extension ?: "unknown")
    }

    private fun detectSignature(bytes: ByteArray): String? {
        if (bytes.size >= 5 && String(bytes, 0, 5, Charsets.US_ASCII) == "%PDF-") return "pdf"
        if (bytes.size >= 8 && bytes[0] == 0x89.toByte() && String(bytes, 1, 3, Charsets.US_ASCII) == "PNG") return "png"
        if (bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()) return "jpeg"
        if (bytes.size >= 6 && String(bytes, 0, 6, Charsets.US_ASCII) in setOf("GIF87a", "GIF89a")) return "gif"
        if (bytes.size >= 12 && String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF") {
            return when (String(bytes, 8, 4, Charsets.US_ASCII)) { "WEBP" -> "webp"; "WAVE" -> "wav"; else -> null }
        }
        if (bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() &&
            bytes[2] in setOf(0x03.toByte(), 0x05.toByte(), 0x07.toByte())) return "zip-container"
        if (bytes.size >= 3 && String(bytes, 0, 3, Charsets.US_ASCII) == "ID3") return "mp3"
        if (bytes.size >= 4 && String(bytes, 0, 4, Charsets.US_ASCII) == "fLaC") return "flac"
        if (bytes.size >= 4 && bytes[0] == 0x1A.toByte() && bytes[1] == 0x45.toByte() &&
            bytes[2] == 0xDF.toByte() && bytes[3] == 0xA3.toByte()) return "mkv"
        return null
    }
}

object DocumentInputValidator {
    const val DEFAULT_MAX_BYTES = 64L * 1024 * 1024
    fun validate(input: DocumentInput, maxBytes: Long = DEFAULT_MAX_BYTES) {
        require(input.sourceFilename.isNotBlank()) { "Nama file sumber kosong." }
        require(input.sourceFilename.none { it == '\u0000' || it == '\n' || it == '\r' }) { "Nama file mengandung karakter kontrol." }
        require(maxBytes > 0) { "Batas ukuran file harus lebih besar dari nol." }
        input.sizeBytes?.let {
            require(it >= 0) { "Ukuran file tidak valid." }
            require(it <= maxBytes) { "Ukuran file melebihi batas " + (maxBytes / (1024 * 1024)) + " MB." }
        }
    }
}

object MarkdownNormalizer {
    fun normalize(markdown: String): String {
        val normalized = markdown.replace("\r\n", "\n").replace('\r', '\n')
            .lineSequence().map { it.trimEnd() }.joinToString("\n").trim()
        return normalized.replace(Regex("\n{3,}"), "\n\n").let { if (it.isEmpty()) "" else it + "\n" }
    }
}

class ConverterManager(converters: List<DocumentConverter> = emptyList()) {
    private val registered = converters.sortedBy { it.priority }
    fun register(converter: DocumentConverter): ConverterManager {
        require(registered.none { it.id == converter.id }) { "Converter ID duplikat: " + converter.id }
        return ConverterManager(registered + converter)
    }
    fun convert(input: DocumentInput, metadata: DocumentMetadata): ExtractedDocument {
        val compatible = registered.filter { it.accepts(input, metadata.sourceFormat) }
        if (compatible.isEmpty()) throw UnsupportedDocumentFormatException(metadata.sourceFormat)
        val failures = mutableListOf<String>()
        for (converter in compatible) {
            try {
                val extracted = converter.convert(input, metadata)
                if (extracted.markdown.isBlank()) { failures += converter.id + ": hasil ekstraksi kosong."; continue }
                return if (failures.isEmpty()) extracted else extracted.copy(
                    warnings = extracted.warnings + failures.map { "Fallback converter: " + it }
                )
            } catch (error: java.util.concurrent.CancellationException) {
                throw error
            } catch (error: Exception) {
                failures += converter.id + ": " + (error.message ?: error::class.java.simpleName)
            }
        }
        throw DocumentConversionException(metadata.sourceFormat, failures)
    }
}

class DocumentProcessingEngine(private val converters: ConverterManager) {
    fun process(input: DocumentInput): DocumentResult {
        val started = System.nanoTime()
        DocumentInputValidator.validate(input)
        val format = DocumentFormatDetector.detect(input)
        val metadata = DocumentMetadata(input.sourceFilename, format, input.mimeType, input.sizeBytes)
        val extracted = converters.convert(input, metadata)
        val markdown = MarkdownNormalizer.normalize(extracted.markdown)
        require(markdown.isNotBlank()) { "Converter tidak menghasilkan Markdown yang dapat digunakan." }
        return DocumentResult(
            java.util.UUID.randomUUID().toString(), input.sourceFilename.substringBeforeLast('.', input.sourceFilename),
            input.sourceFilename, format, markdown, extracted.metadata,
            if (extracted.partial || extracted.warnings.isNotEmpty()) ProcessingStatus.PARTIAL else ProcessingStatus.SUCCESS,
            extracted.warnings, (System.nanoTime() - started) / 1_000_000
        )
    }
}
