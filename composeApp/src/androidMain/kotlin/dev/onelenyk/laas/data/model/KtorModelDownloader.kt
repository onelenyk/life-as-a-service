package dev.onelenyk.laas.data.model

import android.util.Log
import io.ktor.client.*
import io.ktor.client.plugins.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.utils.io.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

class KtorModelDownloader(
    private val httpClient: HttpClient,
    private val modelManager: ModelManager
) : ModelDownloader {

    override suspend fun downloadModel(
        url: String,
        modelName: String,
        onProgress: (Float) -> Unit,
        onSuccess: (File) -> Unit,
        onError: (Exception) -> Unit
    ) {
        withContext(Dispatchers.IO) {
            try {
                Log.d("ModelDownloader", "Starting download: $url")
                
                // Download the ZIP file
                val zipFile = File(modelManager.getModelsDirectory(), "$modelName.zip")
                downloadFile(url, zipFile, onProgress)
                
                Log.d("ModelDownloader", "Download complete, extracting...")
                
                // Extract the ZIP file
                val extractedDir = File(modelManager.getModelsDirectory(), modelName)
                extractZip(zipFile, extractedDir)
                
                // Delete the ZIP file
                zipFile.delete()
                
                Log.d("ModelDownloader", "Extraction complete: ${extractedDir.absolutePath}")
                
                withContext(Dispatchers.Main) {
                    onSuccess(extractedDir)
                }
            } catch (e: Exception) {
                Log.e("ModelDownloader", "Download failed", e)
                withContext(Dispatchers.Main) {
                    onError(e)
                }
            }
        }
    }

    private suspend fun downloadFile(
        url: String,
        destination: File,
        onProgress: (Float) -> Unit
    ) {
        httpClient.prepareGet(url).execute { response ->
            if (!response.status.isSuccess()) {
                throw Exception("HTTP error: ${response.status}")
            }

            val contentLength = response.contentLength() ?: -1L
            val channel = response.bodyAsChannel()
            
            destination.parentFile?.mkdirs()
            
            // Use temporary file to avoid corrupted partial downloads
            val tempFile = File(destination.parentFile, "${destination.name}.tmp")
            
            try {
                FileOutputStream(tempFile).use { output ->
                    var totalBytesRead = 0L
                    val buffer = ByteArray(8192)
                    
                    while (!channel.isClosedForRead) {
                        val bytesRead = channel.readAvailable(buffer, 0, buffer.size)
                        if (bytesRead == -1) break
                        
                        output.write(buffer, 0, bytesRead)
                        totalBytesRead += bytesRead
                        
                        if (contentLength > 0) {
                            val progress = totalBytesRead.toFloat() / contentLength.toFloat()
                            withContext(Dispatchers.Main) {
                                onProgress(progress)
                            }
                        }
                    }
                    
                    // Ensure all data is written
                    output.flush()
                }
                
                // Verify download completed
                if (contentLength > 0 && tempFile.length() != contentLength) {
                    throw Exception("Download incomplete: expected $contentLength bytes, got ${tempFile.length()}")
                }
                
                // Move temp file to final destination
                if (destination.exists()) {
                    destination.delete()
                }
                tempFile.renameTo(destination)
                
                Log.d("ModelDownloader", "Downloaded ${tempFile.length()} bytes to ${destination.absolutePath}")
            } catch (e: Exception) {
                // Clean up temp file on error
                tempFile.delete()
                throw e
            }
        }
    }

    private fun extractZip(zipFile: File, destinationDir: File) {
        // Verify ZIP file exists and is not empty
        if (!zipFile.exists() || zipFile.length() == 0L) {
            throw Exception("ZIP file is missing or empty: ${zipFile.absolutePath}")
        }

        Log.d("ModelDownloader", "Extracting ZIP (${zipFile.length()} bytes) to ${destinationDir.absolutePath}")

        // Clear destination directory if it exists to ensure clean extraction
        if (destinationDir.exists()) {
            destinationDir.deleteRecursively()
        }
        destinationDir.mkdirs()

        try {
            ZipInputStream(zipFile.inputStream().buffered()).use { zis ->
                var entry = zis.nextEntry
                var fileCount = 0

                while (entry != null) {
                    val file = File(destinationDir, entry.name)

                    // Security check: prevent path traversal
                    if (!file.canonicalPath.startsWith(destinationDir.canonicalPath)) {
                        throw Exception("ZIP entry outside destination directory: ${entry.name}")
                    }

                    if (entry.isDirectory) {
                        file.mkdirs()
                    } else {
                        file.parentFile?.mkdirs()
                        FileOutputStream(file).use { output ->
                            zis.copyTo(output, bufferSize = 8192)
                            output.flush()
                        }
                        fileCount++
                    }

                    zis.closeEntry()
                    entry = zis.nextEntry
                }

                Log.d("ModelDownloader", "Extracted $fileCount files into ${destinationDir.absolutePath}")

                if (fileCount == 0) {
                    throw Exception("No files extracted from ZIP")
                }
            }
            
            // Post-extraction flattening:
            // Check if the destination directory contains exactly one subdirectory and no files
            val files = destinationDir.listFiles()
            if (files != null && files.size == 1 && files[0].isDirectory) {
                val nestedDir = files[0]
                Log.d("ModelDownloader", "Detected nested directory: ${nestedDir.name}, flattening...")
                
                // Move all children of nestedDir to destinationDir
                val children = nestedDir.listFiles()
                if (children != null) {
                    for (child in children) {
                        val target = File(destinationDir, child.name)
                        if (!child.renameTo(target)) {
                            // Fallback if rename fails (e.g. across mount points, though unlikely here)
                            Log.w("ModelDownloader", "Rename failed for ${child.name}, trying copy/delete")
                            child.copyRecursively(target, overwrite = true)
                            child.deleteRecursively()
                        }
                    }
                }
                // Delete the empty nested directory
                nestedDir.delete()
                Log.d("ModelDownloader", "Flattening complete")
            }
            
        } catch (e: Exception) {
            // Clean up partial extraction on error
            Log.e("ModelDownloader", "Extraction failed, cleaning up", e)
            destinationDir.deleteRecursively()
            throw e
        }
    }
}
