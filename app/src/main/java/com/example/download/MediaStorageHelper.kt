package com.example.download

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import com.example.data.local.DownloadedMediaEntity
import com.example.data.local.FolderOrganizationMode
import com.example.extractor.MediaType
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SavedFileResult(
  val uriString: String,
  val relativePath: String,
  val albumName: String,
  val fileSizeBytes: Long,
  val yearMonth: String,
)

class MediaStorageHelper(private val context: Context) {

  fun getDeviceFreeBytes(): Long {
    return runCatching {
      val stat = StatFs(Environment.getDataDirectory().path)
      stat.availableBytes
    }.getOrDefault(0L)
  }

  fun getDeviceTotalBytes(): Long {
    return runCatching {
      val stat = StatFs(Environment.getDataDirectory().path)
      stat.totalBytes
    }.getOrDefault(0L)
  }

  fun isUriAccessible(uriString: String): Boolean {
    if (uriString.isBlank()) return false
    return runCatching {
      val uri = Uri.parse(uriString)
      if (uri.scheme == "file") {
        File(uri.path.orEmpty()).exists()
      } else {
        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
      }
    }.getOrDefault(false)
  }

  fun buildSubFolder(
    channelHandle: String,
    mediaType: MediaType,
    orgMode: FolderOrganizationMode,
    yearMonth: String,
  ): Pair<String, String> {
    val safeHandle = sanitizeSegment(channelHandle.ifBlank { "unknown" })
    return when (orgMode) {
      FolderOrganizationMode.BY_CHANNEL -> safeHandle to "@$safeHandle"
      FolderOrganizationMode.BY_YEAR_MONTH -> yearMonth to yearMonth
      FolderOrganizationMode.BY_MEDIA_TYPE -> {
        val typeFolder =
          when (mediaType) {
            MediaType.VIDEO -> "Videos"
            MediaType.PHOTO_SLIDE -> "Photos"
            MediaType.AUDIO -> "Audio"
          }
        typeFolder to typeFolder
      }
    }
  }

  fun currentYearMonth(): String =
    SimpleDateFormat("yyyy-MM", Locale.US).format(Date())

  private val partialDir: File
    get() = File(context.cacheDir, "nexodl_partial").apply { mkdirs() }

  private fun taskPrefix(taskId: String): String {
    val hashTag = taskId.hashCode().toUInt().toString(16).padStart(8, '0')
    return "${sanitizeFileName(taskId, 32)}_${hashTag}_"
  }

  fun getPartialFile(taskId: String, partKey: String = "main"): File {
    val safePart = sanitizeFileName(partKey, 20)
    return File(partialDir, "${taskPrefix(taskId)}${safePart}.part")
  }

  fun deletePartialFilesForTask(taskId: String) {
    val dir = partialDir
    if (!dir.exists()) return
    val prefix = taskPrefix(taskId)
    dir.listFiles()?.forEach { file ->
      if (file.isFile && file.name.startsWith(prefix)) {
        runCatching { file.delete() }
      }
    }
  }

  fun cleanupStaleOrOrphanedPartialFiles(resumableTaskIds: Set<String>) {
    val dir = partialDir
    if (!dir.exists()) return
    val activePrefixes = resumableTaskIds.map { taskPrefix(it) }.toSet()
    dir.listFiles()?.forEach { file ->
      if (file.isFile && file.name.endsWith(".part")) {
        val belongsToActive = activePrefixes.any { prefix -> file.name.startsWith(prefix) }
        if (!belongsToActive) {
          runCatching { file.delete() }
        }
      }
    }
  }

  fun writeStreamToPartialFile(
    inputStream: InputStream,
    partFile: File,
    append: Boolean,
    existingOffset: Long,
    onTotalBytes: (Long) -> Unit,
  ): Long {
    partFile.parentFile?.mkdirs()
    val buffer = ByteArray(16 * 1024)
    var total = existingOffset
    var lastReport = existingOffset
    BufferedOutputStream(FileOutputStream(partFile, append), 16 * 1024).use { out ->
      while (true) {
        val read = inputStream.read(buffer)
        if (read == -1) break
        out.write(buffer, 0, read)
        total += read
        if (total - lastReport >= 32 * 1024) {
          onTotalBytes(total)
          lastReport = total
        }
      }
      out.flush()
    }
    onTotalBytes(total)
    return total
  }

  fun commitPartialFileToMediaStore(
    partFile: File,
    fileName: String,
    mimeType: String,
    mediaType: MediaType,
    channelHandle: String,
    orgMode: FolderOrganizationMode,
  ): SavedFileResult {
    val saved =
      FileInputStream(partFile).use { input ->
        saveStreamToMediaStore(
          inputStream = input,
          fileName = fileName,
          mimeType = mimeType,
          mediaType = mediaType,
          channelHandle = channelHandle,
          orgMode = orgMode,
          onBytesProgress = {},
        )
      }
    runCatching { partFile.delete() }
    return saved
  }

  fun saveStreamToMediaStore(
    inputStream: InputStream,
    fileName: String,
    mimeType: String,
    mediaType: MediaType,
    channelHandle: String,
    orgMode: FolderOrganizationMode,
    onBytesProgress: (Long) -> Unit,
  ): SavedFileResult {
    val ym = currentYearMonth()
    val (subFolder, albumName) = buildSubFolder(channelHandle, mediaType, orgMode, ym)
    val baseDir =
      when (mediaType) {
        MediaType.VIDEO -> Environment.DIRECTORY_MOVIES
        MediaType.PHOTO_SLIDE -> Environment.DIRECTORY_PICTURES
        MediaType.AUDIO -> Environment.DIRECTORY_MUSIC
      }
    val relativePath = "$baseDir/NexoDL/$subFolder/"

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      val collection =
        when (mediaType) {
          MediaType.VIDEO -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
          MediaType.PHOTO_SLIDE -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
          MediaType.AUDIO -> MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
      val values =
        ContentValues().apply {
          put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
          put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
          put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
          put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
      val uri =
        context.contentResolver.insert(collection, values)
          ?: throw IllegalStateException("MediaStore failed to allocate file URI for $fileName")

      var totalCopied = 0L
      try {
        context.contentResolver.openOutputStream(uri)?.use { out ->
          totalCopied = copyWithProgress(inputStream, out, onBytesProgress)
        } ?: throw IllegalStateException("Unable to open output stream for $uri")

        val doneValues = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
        context.contentResolver.update(uri, doneValues, null, null)
        return SavedFileResult(
          uriString = uri.toString(),
          relativePath = relativePath,
          albumName = albumName,
          fileSizeBytes = totalCopied,
          yearMonth = ym,
        )
      } catch (t: Throwable) {
        runCatching { context.contentResolver.delete(uri, null, null) }
        throw t
      }
    } else {
      @Suppress("DEPRECATION")
      val rootPublic = Environment.getExternalStoragePublicDirectory(baseDir)
      val targetDir = File(rootPublic, "NexoDL/$subFolder").apply { mkdirs() }
      val targetFile = File(targetDir, fileName)
      val totalCopied =
        targetFile.outputStream().use { out -> copyWithProgress(inputStream, out, onBytesProgress) }
      return SavedFileResult(
        uriString = Uri.fromFile(targetFile).toString(),
        relativePath = relativePath,
        albumName = albumName,
        fileSizeBytes = totalCopied,
        yearMonth = ym,
      )
    }
  }

  /**
   * Moves an existing media file to a new album/subfolder while preserving its MediaStore integrity
   * so Room database history (externalId) remains intact.
   */
  fun moveMediaToAlbum(
    entity: DownloadedMediaEntity,
    newAlbumRaw: String,
  ): Pair<String, String>? {
    val cleanAlbum = sanitizeSegment(newAlbumRaw.ifBlank { "Custom" })
    val baseDir =
      when (entity.mediaType) {
        MediaType.VIDEO -> Environment.DIRECTORY_MOVIES
        MediaType.PHOTO_SLIDE -> Environment.DIRECTORY_PICTURES
        MediaType.AUDIO -> Environment.DIRECTORY_MUSIC
      }
    val newRelativePath = "$baseDir/NexoDL/$cleanAlbum/"
    val srcUri = Uri.parse(entity.localUri)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && srcUri.scheme == "content") {
      val updated =
        runCatching {
          val values = ContentValues().apply { put(MediaStore.MediaColumns.RELATIVE_PATH, newRelativePath) }
          context.contentResolver.update(srcUri, values, null, null)
        }.getOrDefault(0)
      if (updated > 0) {
        return entity.localUri to newRelativePath
      }

      // Copy-verify-delete fallback when OEM MediaStore blocks in-place RELATIVE_PATH updates
      val collection =
        when (entity.mediaType) {
          MediaType.VIDEO -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
          MediaType.PHOTO_SLIDE -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
          MediaType.AUDIO -> MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
      val ext =
        when (entity.mediaType) {
          MediaType.VIDEO -> "mp4"
          MediaType.PHOTO_SLIDE -> "jpg"
          MediaType.AUDIO -> "mp3"
        }
      val mime =
        when (entity.mediaType) {
          MediaType.VIDEO -> "video/mp4"
          MediaType.PHOTO_SLIDE -> "image/jpeg"
          MediaType.AUDIO -> "audio/mpeg"
        }
      val values =
        ContentValues().apply {
          put(MediaStore.MediaColumns.DISPLAY_NAME, "${entity.externalId}_${System.currentTimeMillis()}.$ext")
          put(MediaStore.MediaColumns.MIME_TYPE, mime)
          put(MediaStore.MediaColumns.RELATIVE_PATH, newRelativePath)
          put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
      val dstUri = context.contentResolver.insert(collection, values) ?: return null
      val copiedOk =
        runCatching {
          context.contentResolver.openInputStream(srcUri)?.use { input ->
            context.contentResolver.openOutputStream(dstUri)?.use { output ->
              input.copyTo(output)
            }
          }
          val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
          context.contentResolver.update(dstUri, done, null, null)
          context.contentResolver.delete(srcUri, null, null)
          true
        }.getOrDefault(false)

      if (!copiedOk) {
        runCatching { context.contentResolver.delete(dstUri, null, null) }
        return null
      }
      return dstUri.toString() to newRelativePath
    }

    if (srcUri.scheme == "file") {
      val srcFile = File(srcUri.path.orEmpty())
      if (!srcFile.exists()) return null
      @Suppress("DEPRECATION")
      val dstDir = File(Environment.getExternalStoragePublicDirectory(baseDir), "NexoDL/$cleanAlbum").apply { mkdirs() }
      val dstFile = File(dstDir, srcFile.name)
      if (srcFile.renameTo(dstFile)) {
        return Uri.fromFile(dstFile).toString() to newRelativePath
      }
    }
    return null
  }

  fun deletePhysicalMedia(uriString: String): Boolean {
    if (uriString.isBlank()) return true
    return runCatching {
      val uri = Uri.parse(uriString)
      if (uri.scheme == "file") {
        val f = File(uri.path.orEmpty())
        !f.exists() || f.delete()
      } else {
        context.contentResolver.delete(uri, null, null) >= 0
      }
    }.getOrDefault(false)
  }

  private fun copyWithProgress(
    input: InputStream,
    output: OutputStream,
    onBytes: (Long) -> Unit,
  ): Long {
    val buffer = ByteArray(16 * 1024)
    var total = 0L
    var lastReport = 0L
    while (true) {
      val read = input.read(buffer)
      if (read == -1) break
      output.write(buffer, 0, read)
      total += read
      if (total - lastReport >= 64 * 1024) {
        onBytes(total)
        lastReport = total
      }
    }
    output.flush()
    onBytes(total)
    return total
  }

  fun sanitizeFileName(raw: String, maxLen: Int = 36): String {
    val clean = raw.replace(Regex("[^a-zA-Z0-9._-]"), "_").trim('_')
    return clean.take(maxLen).ifBlank { "media" }
  }

  private fun sanitizeSegment(raw: String): String =
    raw.replace(Regex("[^a-zA-Z0-9._-]"), "_").trim('_').ifBlank { "Nexo" }
}
