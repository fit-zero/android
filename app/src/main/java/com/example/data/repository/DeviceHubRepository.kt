package com.example.data.repository

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import com.example.data.model.DeviceFileItem
import com.example.data.model.FileFilterCategory
import com.example.data.model.FileSortOption
import com.example.data.model.InstalledAppInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.Locale

class DeviceHubRepository(private val context: Context) {

    private val appContext = context.applicationContext

    suspend fun loadInstalledApps(): List<InstalledAppInfo> = withContext(Dispatchers.IO) {
        val pm = appContext.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolveInfos = pm.queryIntentActivities(launcherIntent, PackageManager.MATCH_ALL)
        val selfPackage = appContext.packageName

        resolveInfos
            .asSequence()
            .filter { it.activityInfo?.packageName != null && it.activityInfo.packageName != selfPackage }
            .distinctBy { it.activityInfo.packageName }
            .map { info ->
                val pkg = info.activityInfo.packageName
                val label = info.loadLabel(pm)?.toString()?.trim().orEmpty().ifBlank { pkg }
                val icon = try {
                    info.loadIcon(pm)
                } catch (_: Exception) {
                    null
                }
                InstalledAppInfo(packageName = pkg, label = label, icon = icon)
            }
            .sortedBy { it.label.lowercase(Locale.ROOT) }
            .toList()
    }

    fun launchApp(packageName: String): Boolean {
        val launchIntent = appContext.packageManager.getLaunchIntentForPackage(packageName)
            ?: return false
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            appContext.startActivity(launchIntent)
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun scanFolderTree(treeUriString: String): List<DeviceFileItem> =
        withContext(Dispatchers.IO) {
            if (treeUriString.isBlank()) return@withContext emptyList()
            val treeUri = Uri.parse(treeUriString)
            val rootDoc = DocumentFile.fromTreeUri(appContext, treeUri) ?: return@withContext emptyList()
            if (!rootDoc.canRead()) return@withContext emptyList()

            rootDoc.listFiles()
                .mapNotNull { doc ->
                    val name = doc.name ?: return@mapNotNull null
                    val isDir = doc.isDirectory
                    val mime = doc.type ?: if (isDir) "vnd.android.document/directory" else "*/*"
                    DeviceFileItem(
                        uriString = doc.uri.toString(),
                        name = name,
                        mimeType = mime,
                        sizeBytes = if (isDir) 0L else doc.length(),
                        lastModifiedMs = doc.lastModified(),
                        category = classifyMime(mime, name),
                        isDirectory = isDir
                    )
                }
        }

    fun inspectSingleUri(uri: Uri): DeviceFileItem? {
        var displayName = uri.lastPathSegment ?: "ไฟล์ในเครื่อง"
        var sizeBytes = 0L
        var lastModified = System.currentTimeMillis()
        val mime = appContext.contentResolver.getType(uri) ?: "*/*"

        try {
            appContext.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) {
                        displayName = cursor.getString(nameIdx) ?: displayName
                    }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        sizeBytes = cursor.getLong(sizeIdx)
                    }
                }
            }
            val doc = DocumentFile.fromSingleUri(appContext, uri)
            if (doc != null && doc.lastModified() > 0L) {
                lastModified = doc.lastModified()
            }
        } catch (_: Exception) {
        }

        return DeviceFileItem(
            uriString = uri.toString(),
            name = displayName,
            mimeType = mime,
            sizeBytes = sizeBytes,
            lastModifiedMs = lastModified,
            category = classifyMime(mime, displayName),
            isDirectory = false
        )
    }

    fun sortAndFilterFiles(
        files: List<DeviceFileItem>,
        sortOption: FileSortOption,
        filterCategory: FileFilterCategory,
        query: String
    ): List<DeviceFileItem> {
        val cleanQuery = query.trim().lowercase(Locale.ROOT)
        val filtered = files.filter { item ->
            val matchesCategory = filterCategory == FileFilterCategory.ALL || item.category == filterCategory
            val matchesQuery = cleanQuery.isEmpty() || item.name.lowercase(Locale.ROOT).contains(cleanQuery)
            matchesCategory && matchesQuery
        }

        return when (sortOption) {
            FileSortOption.DATE_DESC -> filtered.sortedByDescending { it.lastModifiedMs }
            FileSortOption.DATE_ASC -> filtered.sortedBy { it.lastModifiedMs }
            FileSortOption.SIZE_DESC -> filtered.sortedByDescending { it.sizeBytes }
            FileSortOption.SIZE_ASC -> filtered.sortedBy { it.sizeBytes }
            FileSortOption.NAME_ASC -> filtered.sortedBy { it.name.lowercase(Locale.ROOT) }
        }
    }

    fun openFileWithSystemChooser(file: DeviceFileItem): Boolean {
        return try {
            val uri = Uri.parse(file.uriString)
            val mime = if (file.mimeType.isBlank()) "*/*" else file.mimeType
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(viewIntent, "เปิดไฟล์ด้วยแอป...").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(chooser)
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun readTextPreview(uriString: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val uri = Uri.parse(uriString)
            appContext.contentResolver.openInputStream(uri)?.use { stream ->
                BufferedReader(InputStreamReader(stream)).use { reader ->
                    val sb = StringBuilder()
                    var line: String?
                    var count = 0
                    while (reader.readLine().also { line = it } != null && count < 250) {
                        sb.append(line).append('\n')
                        count++
                    }
                    Result.success(sb.toString().ifBlank { "(ไฟล์ว่าง)" })
                }
            } ?: Result.failure(IllegalStateException("ไม่สามารถเปิดอ่านไฟล์นี้ได้"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun classifyMime(mime: String, name: String): FileFilterCategory {
        val lowerMime = mime.lowercase(Locale.ROOT)
        val lowerName = name.lowercase(Locale.ROOT)
        return when {
            lowerMime.startsWith("image/") || lowerName.endsWith(".jpg") || lowerName.endsWith(".png") || lowerName.endsWith(".webp") ->
                FileFilterCategory.IMAGES
            lowerMime.startsWith("audio/") || lowerName.endsWith(".mp3") || lowerName.endsWith(".wav") || lowerName.endsWith(".m4a") ->
                FileFilterCategory.AUDIO
            lowerMime.startsWith("video/") || lowerName.endsWith(".mp4") || lowerName.endsWith(".mkv") || lowerName.endsWith(".mov") ->
                FileFilterCategory.VIDEO
            lowerMime.contains("pdf") || lowerMime.startsWith("text/") ||
                lowerMime.contains("document") || lowerMime.contains("sheet") ||
                lowerName.endsWith(".pdf") || lowerName.endsWith(".txt") ||
                lowerName.endsWith(".doc") || lowerName.endsWith(".docx") ||
                lowerName.endsWith(".xls") || lowerName.endsWith(".xlsx") ||
                lowerName.endsWith(".csv") || lowerName.endsWith(".json") ->
                FileFilterCategory.DOCS
            else -> FileFilterCategory.OTHER
        }
    }
}
