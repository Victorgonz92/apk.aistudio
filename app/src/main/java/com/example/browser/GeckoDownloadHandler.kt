package com.example.browser

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.R
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.WebResponse

class GeckoDownloadHandler(
  private val appContext: Context,
  private val scope: CoroutineScope,
) {

  private data class DownloadOutcome(
    val success: Boolean,
    val apkFileForInstall: File? = null,
  )

  fun enqueueDownload(response: WebResponse) {
    val bodyStream = response.body
    val contentDisposition = findHeaderIgnoreCase(response.headers, "Content-Disposition")
    val rawContentType = findHeaderIgnoreCase(response.headers, "Content-Type")
    val mimeType = normalizeMimeType(rawContentType)
    val fileName = resolveFileName(contentDisposition, mimeType, response.uri)
    val isApk = fileName.endsWith(".apk", ignoreCase = true)

    if (bodyStream == null) {
      scope.launch(Dispatchers.Main) {
        Toast.makeText(
            appContext,
            appContext.getString(R.string.download_failed, fileName),
            Toast.LENGTH_LONG,
          )
          .show()
      }
      return
    }

    scope.launch(Dispatchers.Main) {
      Toast.makeText(
          appContext,
          appContext.getString(R.string.download_started, fileName),
          Toast.LENGTH_SHORT,
        )
        .show()

      val outcome =
        withContext(Dispatchers.IO) {
          saveStreamToDownloads(
            inputStream = bodyStream,
            fileName = fileName,
            mimeType = mimeType,
            prepareApkForInstall = isApk,
          )
        }

      val messageRes =
        if (outcome.success) R.string.download_completed else R.string.download_failed
      Toast.makeText(
          appContext,
          appContext.getString(messageRes, fileName),
          Toast.LENGTH_LONG,
        )
        .show()

      if (outcome.success && isApk && outcome.apkFileForInstall != null) {
        launchApkInstaller(outcome.apkFileForInstall)
      }
    }
  }

  private fun saveStreamToDownloads(
    inputStream: InputStream,
    fileName: String,
    mimeType: String,
    prepareApkForInstall: Boolean,
  ): DownloadOutcome {
    return runCatching {
      inputStream.use { input ->
        if (prepareApkForInstall) {
          val cachedApk = writeToApkCache(input, fileName)
          FileInputStream(cachedApk).use { apkInput ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
              saveViaMediaStore(apkInput, fileName, APK_MIME_TYPE)
            } else {
              saveViaAppExternalDownloads(apkInput, fileName)
            }
          }
          DownloadOutcome(success = true, apkFileForInstall = cachedApk)
        } else {
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveViaMediaStore(input, fileName, mimeType)
          } else {
            saveViaAppExternalDownloads(input, fileName)
          }
          DownloadOutcome(success = true)
        }
      }
    }.getOrElse {
      DownloadOutcome(success = false)
    }
  }

  private fun writeToApkCache(
    inputStream: InputStream,
    fileName: String,
  ): File {
    val apkDir = File(appContext.cacheDir, "apks").apply {
      if (!exists()) mkdirs()
      listFiles()?.forEach { oldFile -> oldFile.delete() }
    }
    val targetFile = File(apkDir, fileName)
    FileOutputStream(targetFile).use { output ->
      inputStream.copyTo(output, bufferSize = DEFAULT_BUFFER_SIZE)
      output.flush()
    }
    return targetFile
  }

  private fun launchApkInstaller(apkFile: File) {
    runCatching {
      val contentUri =
        FileProvider.getUriForFile(
          appContext,
          "${appContext.packageName}.fileprovider",
          apkFile,
        )
      val installIntent =
        Intent(Intent.ACTION_VIEW).apply {
          setDataAndType(contentUri, APK_MIME_TYPE)
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      appContext.startActivity(installIntent)
    }.onFailure {
      Toast.makeText(
          appContext,
          appContext.getString(R.string.apk_installer_failed),
          Toast.LENGTH_LONG,
        )
        .show()
    }
  }

  private fun saveViaMediaStore(
    inputStream: InputStream,
    fileName: String,
    mimeType: String,
  ) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return

    val resolver = appContext.contentResolver
    val values =
      ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, fileName)
        put(MediaStore.Downloads.MIME_TYPE, mimeType)
        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        put(MediaStore.Downloads.IS_PENDING, 1)
      }

    val uri =
      resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        ?: error("Unable to create MediaStore download entry")

    try {
      resolver.openOutputStream(uri)?.use { output ->
        inputStream.copyTo(output, bufferSize = DEFAULT_BUFFER_SIZE)
        output.flush()
      } ?: error("Unable to open MediaStore output stream")

      val completedValues =
        ContentValues().apply {
          put(MediaStore.Downloads.IS_PENDING, 0)
        }
      resolver.update(uri, completedValues, null, null)
    } catch (error: Throwable) {
      resolver.delete(uri, null, null)
      throw error
    }
  }

  private fun saveViaAppExternalDownloads(
    inputStream: InputStream,
    fileName: String,
  ) {
    val downloadsDir =
      appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        ?: appContext.filesDir
    if (!downloadsDir.exists()) {
      downloadsDir.mkdirs()
    }
    val targetFile = File(downloadsDir, fileName)
    FileOutputStream(targetFile).use { output ->
      inputStream.copyTo(output, bufferSize = DEFAULT_BUFFER_SIZE)
      output.flush()
    }
  }

  private fun findHeaderIgnoreCase(
    headers: Map<String, String>,
    headerName: String,
  ): String? {
    return headers.entries.firstOrNull { it.key.equals(headerName, ignoreCase = true) }?.value
  }

  private fun normalizeMimeType(rawContentType: String?): String {
    val cleaned = rawContentType?.substringBefore(';')?.trim()?.lowercase(Locale.US)
    return if (cleaned.isNullOrBlank()) {
      "application/octet-stream"
    } else {
      cleaned
    }
  }

  private fun resolveFileName(
    contentDisposition: String?,
    mimeType: String,
    uri: String,
  ): String {
    val fromDisposition = parseContentDispositionFileName(contentDisposition)
    if (!fromDisposition.isNullOrBlank()) {
      return sanitizeFileName(fromDisposition)
    }

    val extension = resolveExtension(mimeType, uri)
    val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    return "download_$timestamp.$extension"
  }

  private fun parseContentDispositionFileName(contentDisposition: String?): String? {
    if (contentDisposition.isNullOrBlank()) return null

    val rfc5987Regex = Regex("""filename\*\s*=\s*(?:[^']*'[^']*')?([^;]+)""", RegexOption.IGNORE_CASE)
    rfc5987Regex.find(contentDisposition)?.groupValues?.getOrNull(1)?.trim()?.let { encoded ->
      val unquoted = encoded.trim('"', '\'')
      if (unquoted.isNotBlank()) {
        return runCatching {
          URLDecoder.decode(unquoted, StandardCharsets.UTF_8.name())
        }.getOrDefault(unquoted)
      }
    }

    val standardRegex = Regex("""filename\s*=\s*"([^"]+)"|filename\s*=\s*([^;]+)""", RegexOption.IGNORE_CASE)
    standardRegex.find(contentDisposition)?.let { match ->
      val quoted = match.groupValues.getOrNull(1)?.trim()
      val unquoted = match.groupValues.getOrNull(2)?.trim()
      val candidate = quoted?.takeIf { it.isNotBlank() } ?: unquoted?.takeIf { it.isNotBlank() }
      if (!candidate.isNullOrBlank()) {
        return candidate.trim('"', '\'')
      }
    }

    return null
  }

  private fun resolveExtension(mimeType: String, uri: String): String {
    return when {
      mimeType == APK_MIME_TYPE -> "apk"
      mimeType in ZIP_MIME_TYPES -> "zip"
      uri.substringBefore('?').endsWith(".apk", ignoreCase = true) -> "apk"
      uri.substringBefore('?').endsWith(".zip", ignoreCase = true) -> "zip"
      else -> {
        MimeTypeMap.getSingleton()
          .getExtensionFromMimeType(mimeType)
          ?.takeIf { it.isNotBlank() }
          ?: "zip"
      }
    }
  }

  private fun sanitizeFileName(rawName: String): String {
    return rawName
      .substringAfterLast('/')
      .substringAfterLast('\\')
      .replace(Regex("""[\r\n\t\u0000]"""), "")
      .trim()
      .ifBlank { "download.zip" }
  }

  companion object {
    private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
    private val ZIP_MIME_TYPES =
      setOf(
        "application/zip",
        "application/x-zip-compressed",
        "application/x-zip",
      )
  }
}
