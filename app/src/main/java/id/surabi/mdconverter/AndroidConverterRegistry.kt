package id.surabi.mdconverter

import java.io.ByteArrayOutputStream

/**
 * Android-native converter adapters registered by format family.
 * Registry selection is active in the production conversion path. Format-specific
 * parsing is being separated incrementally from the shared Android parser dispatcher.
 */
internal object AndroidConverterRegistry {
    private class AndroidFormatConverter(
        override val id: String,
        private val formats: Set<String>,
        override val priority: Int
    ) : DocumentConverter {
        override fun accepts(input: DocumentInput, detectedFormat: String): Boolean =
            detectedFormat in formats && input.context != null && input.uri != null

        override fun convert(input: DocumentInput, metadata: DocumentMetadata): ExtractedDocument {
            val context = input.context ?: error("Context Android tidak tersedia.")
            val uri = input.uri ?: error("Sumber dokumen tidak tersedia.")
            val result = ConverterEngine.convertLegacy(context, uri, input.sourceFilename, metadata.sourceFormat)
            return ExtractedDocument(
                markdown = result.markdown,
                metadata = mapOf(
                    "source_format" to metadata.sourceFormat,
                    "converter" to id,
                    "source_name" to input.sourceFilename
                ) + (metadata.sizeBytes?.let { mapOf("source_size_bytes" to it.toString()) } ?: emptyMap()),
                warnings = result.warnings,
                partial = result.warnings.isNotEmpty()
            )
        }
    }

    private class PlainTextFallback : DocumentConverter {
        override val id = "plain-text-fallback"
        override val priority = 1000
        override fun accepts(input: DocumentInput, detectedFormat: String): Boolean =
            (detectedFormat in SupportedFormats.plainTextTypes || detectedFormat in SupportedFormats.codeTypes) &&
                input.context != null && input.uri != null

        override fun convert(input: DocumentInput, metadata: DocumentMetadata): ExtractedDocument {
            val context = input.context ?: error("Context Android tidak tersedia.")
            val uri = input.uri ?: error("Sumber dokumen tidak tersedia.")
            val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0L
                while (true) {
                    val count = stream.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= DocumentInputValidator.DEFAULT_MAX_BYTES) { "File teks melebihi batas ukuran." }
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            } ?: error("File teks tidak dapat dibuka.")
            val text = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF").replace("\u0000", "")
            require(text.isNotBlank()) { "File teks kosong." }
            val markdown = if (metadata.sourceFormat in setOf("md", "markdown", "mdx")) {
                text.trimEnd()
            } else {
                val longestFence = Regex("`{3,}").findAll(text).maxOfOrNull { it.value.length } ?: 0
                val fence = "`".repeat(maxOf(3, longestFence + 1))
                "$fence${metadata.sourceFormat}\n${text.trimEnd()}\n$fence"
            }
            return ExtractedDocument(
                markdown = "# ${input.sourceFilename.substringBeforeLast('.', input.sourceFilename)}\n\n$markdown",
                metadata = mapOf("source_format" to metadata.sourceFormat, "converter" to id),
                warnings = listOf("Parser utama gagal; konten teks mentah dipertahankan sebagai fallback."),
                partial = true
            )
        }
    }

    fun manager(): ConverterManager = ConverterManager(
        listOf(
            AndroidFormatConverter("android-pdf", setOf("pdf"), 10),
            AndroidFormatConverter("android-office", SupportedFormats.archiveDocumentTypes + setOf("docx"), 20),
            AndroidFormatConverter("android-zip", setOf("zip"), 30),
            AndroidFormatConverter("android-image", SupportedFormats.imageTypes, 40),
            AndroidFormatConverter("android-media", SupportedFormats.audioTypes + SupportedFormats.videoTypes, 50),
            AndroidFormatConverter("android-text-data", SupportedFormats.codeTypes + SupportedFormats.plainTextTypes, 60),
            PlainTextFallback()
        )
    )
}
