package id.surabi.mdconverter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentProcessingArchitectureTest {
    @Test fun detectsPdfFromSignature() {
        assertEquals("pdf", DocumentFormatDetector.detect(DocumentInput("scan.pdf", "application/pdf", 5, "%PDF-".toByteArray())))
    }
    @Test fun rejectsExtensionSignatureMismatch() {
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        assertThrows(DocumentFormatMismatchException::class.java) {
            DocumentFormatDetector.detect(DocumentInput("fake.pdf", "application/pdf", 8, png))
        }
    }
    @Test fun allowsOfficeZipContainer() {
        val zip = byteArrayOf(0x50, 0x4B, 0x03, 0x04)
        assertEquals("docx", DocumentFormatDetector.detect(DocumentInput("report.docx", sizeBytes = 4, signature = zip)))
    }
    @Test fun validatesSizeAndFilename() {
        assertThrows(IllegalArgumentException::class.java) {
            DocumentInputValidator.validate(DocumentInput("large.pdf", sizeBytes = 65L * 1024 * 1024))
        }
        assertThrows(IllegalArgumentException::class.java) { DocumentInputValidator.validate(DocumentInput("../bad\nname.pdf")) }
    }
    @Test fun normalizesWhitespaceAndPreservesHeadings() {
        assertEquals("# Title\n\nParagraph\n", MarkdownNormalizer.normalize("# Title\r\n\r\n\r\nParagraph   \r\n"))
    }
    @Test fun converterManagerUsesFallbackAfterFailure() {
        val failed = object : DocumentConverter {
            override val id = "first"
            override val priority = 1
            override fun accepts(input: DocumentInput, detectedFormat: String) = true
            override fun convert(input: DocumentInput, metadata: DocumentMetadata): ExtractedDocument = error("parser failure")
        }
        val fallback = object : DocumentConverter {
            override val id = "second"
            override val priority = 2
            override fun accepts(input: DocumentInput, detectedFormat: String) = true
            override fun convert(input: DocumentInput, metadata: DocumentMetadata) = ExtractedDocument("# Ready")
        }
        val result = ConverterManager(listOf(fallback, failed)).convert(
            DocumentInput("note.txt", sizeBytes = 4), DocumentMetadata("note.txt", "txt", null, 4)
        )
        assertEquals("# Ready", result.markdown)
        assertTrue(result.warnings.single().contains("Fallback"))
    }
}
