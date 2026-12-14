package id.surabi.mdconverter

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Retains batch state across Activity recreation. Converted Markdown is stored in
 * app-private persistent storage and its metadata is indexed for restoration after
 * process death or device restart.
 */
internal class ConversionViewModel : ViewModel() {
    val files = mutableStateListOf<ConvertedFile>()
    val selectedUris = mutableStateListOf<Uri>()

    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf("Pilih dokumen atau media untuk mulai.")
        private set
    var progress by mutableFloatStateOf(0f)
        private set
    var completed by mutableStateOf(0)
        private set
    var total by mutableStateOf(0)
        private set

    private var conversionJob: Job? = null
    private var historyRestored = false
    private var historyContext: Context? = null

    /** Restores the latest conversion history once per ViewModel instance. */
    fun restoreHistory(context: Context) {
        if (historyRestored) return
        historyRestored = true
        historyContext = context.applicationContext
        files.addAll(ConversionHistoryStore.load(context.applicationContext))
        cleanupOrphanedCacheFiles(File(context.filesDir, "marka-history"))
        if (files.isNotEmpty()) message = "Riwayat dipulihkan: ${files.size} hasil konversi tersedia."
    }

    fun start(context: Context, uris: List<Uri>, outputFolder: Uri?) {
        if (busy || uris.isEmpty()) return
        val appContext = context.applicationContext
        historyContext = appContext

        conversionJob = viewModelScope.launch {
            busy = true
            completed = 0
            total = uris.size
            progress = 0f
            message = "Menyiapkan ${uris.size} file…"
            val historyDirectory = File(appContext.filesDir, "marka-history")
            if (!historyDirectory.exists() && !historyDirectory.mkdirs()) {
                message = "Penyimpanan riwayat tidak dapat disiapkan."
                busy = false
                conversionJob = null
                return@launch
            }
            var savedCount = 0
            val saveErrors = mutableListOf<String>()
            val batchResults = mutableListOf<ConvertedFile>()

            try {
                for (uri in uris) {
                    val converted = withContext(Dispatchers.IO) {
                        val name = runCatching { DocumentStorage.queryName(appContext, uri) }
                            .getOrDefault("dokumen")
                        try {
                            val result = ConverterEngine.convert(appContext, uri, name)
                            val historyFile = File(historyDirectory, "marka-${UUID.randomUUID()}.md")
                            val historyPath = runCatching {
                                historyFile.outputStream().bufferedWriter(Charsets.UTF_8).use { it.write(result.markdown) }
                                historyFile.absolutePath
                            }.getOrElse {
                                historyFile.delete()
                                null
                            }
                            ConvertedFile(
                                id = System.nanoTime(),
                                name = name,
                                format = result.format,
                                markdown = if (historyPath == null) result.markdown else "",
                                warnings = result.warnings,
                                error = null,
                                cacheFilePath = historyPath
                            )
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Exception) {
                            ConvertedFile(
                                id = System.nanoTime(),
                                name = name,
                                format = name.substringAfterLast('.', "unknown"),
                                markdown = "",
                                warnings = emptyList(),
                                error = error.message ?: "Konversi gagal."
                            )
                        }
                    }

                    files.add(converted)
                    batchResults.add(converted)
                    trimHistory()
                    ConversionHistoryStore.save(appContext, files)
                    completed++
                    progress = completed.toFloat() / total.coerceAtLeast(1)
                    message = "Memproses file $completed dari $total…"

                    if (converted.error == null && outputFolder != null) {
                        try {
                            withContext(Dispatchers.IO) {
                                val historyPath = converted.cacheFilePath
                                if (historyPath != null) {
                                    DocumentStorage.saveCachedFile(
                                        appContext, outputFolder,
                                        MarkdownFileNames.fromSource(converted.name), File(historyPath)
                                    )
                                } else {
                                    DocumentStorage.saveToFolder(
                                        appContext, outputFolder,
                                        MarkdownFileNames.fromSource(converted.name), converted.markdown
                                    )
                                }
                            }
                            savedCount++
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Exception) {
                            saveErrors.add(converted.name + ": " + (error.message ?: "gagal disimpan"))
                        }
                    }
                }

                val successCount = batchResults.count { it.error == null }
                message = when {
                    successCount == 0 -> "Batch selesai: tidak ada file yang berhasil dikonversi."
                    outputFolder != null -> {
                        val base = "Batch selesai: $successCount dari ${uris.size} file berhasil dikonversi; $savedCount hasil tersimpan otomatis."
                        if (saveErrors.isEmpty()) base else base + " Gagal menyimpan: " + saveErrors.joinToString("; ")
                    }
                    else -> "Batch selesai: $successCount dari ${uris.size} file berhasil dikonversi. Hasil tetap tersedia; pilih folder keluaran atau ekspor tiap file."
                }
            } catch (error: CancellationException) {
                selectedUris.addAll(uris.drop(completed))
                message = "Proses dibatalkan. $completed dari $total file selesai; hasil tersimpan dipertahankan dan file yang belum diproses dikembalikan ke antrean."
                throw error
            } catch (error: Exception) {
                selectedUris.addAll(uris.drop(completed))
                message = "Proses terhenti: " + (error.message ?: "kesalahan tidak diketahui") + " File yang belum diproses dikembalikan ke antrean."
            } finally {
                busy = false
                conversionJob = null
            }
        }
    }

    private fun trimHistory() {
        while (files.size > ConversionHistoryStore.MAX_ITEMS) files.removeAt(0).deleteCachedContent()
    }

    fun cancel() {
        conversionJob?.cancel()
    }

    /** Removes abandoned history files that are no longer referenced by the index. */
    fun cleanupOrphanedCacheFiles(directory: File) {
        val active = files.mapNotNull { it.cacheFilePath }
            .mapNotNull { runCatching { File(it).canonicalPath }.getOrNull() }.toHashSet()
        directory.listFiles()
            ?.filter { it.name.startsWith("marka-") && it.name.endsWith(".md") &&
                runCatching { it.canonicalPath }.getOrNull() !in active }
            ?.forEach { it.delete() }
    }

    fun clearResults() {
        if (busy) return
        files.forEach { it.deleteCachedContent() }
        files.clear()
        historyContext?.let { ConversionHistoryStore.clear(it) }
        progress = 0f
        completed = 0
        total = 0
        message = "Riwayat konversi dikosongkan."
    }

    override fun onCleared() {
        // History files intentionally survive ViewModel/process teardown.
        super.onCleared()
    }
}
