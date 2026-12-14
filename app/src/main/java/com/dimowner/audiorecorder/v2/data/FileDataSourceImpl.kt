/*
* Copyright 2024 Dmytro Ponomarenko
* Modified in 2026 by the R-Recorder fork.
*
* Licensed under the Apache License, Version 2.0 (the "License");
* you may not use this file except in compliance with the License.
* You may obtain a copy of the License at
*
*     http://www.apache.org/licenses/LICENSE-2.0
*
* Unless required by applicable law or agreed to in writing, software
* distributed under the License is distributed on an "AS IS" BASIS,
* WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
* See the License for the specific language governing permissions and
* limitations under the License.
*/

package com.dimowner.audiorecorder.v2.data

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.webkit.MimeTypeMap
import com.dimowner.audiorecorder.AppConstants
import com.dimowner.audiorecorder.exception.CantCreateFileException
import com.dimowner.audiorecorder.v2.data.extensions.createFile
import com.dimowner.audiorecorder.v2.data.extensions.deleteFileAndChildren
import com.dimowner.audiorecorder.v2.data.extensions.getPrivateMusicStorageDir
import com.dimowner.audiorecorder.v2.data.extensions.markFileAsDeleted
import com.dimowner.audiorecorder.v2.data.extensions.renameFileWithExtension
import com.dimowner.audiorecorder.v2.data.extensions.requestAllocateSpace
import com.dimowner.audiorecorder.v2.data.extensions.unmarkFileAsDeleted
import com.dimowner.audiorecorder.v2.data.model.CopyRename
import com.dimowner.audiorecorder.v2.data.model.StorageLocation
import dagger.hilt.android.qualifiers.ApplicationContext
import timber.log.Timber
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** Name of the app's folder inside the shared Recordings folder. */
private const val PUBLIC_DIR_NAME = "R-Recorder"

@Singleton
class FileDataSourceImpl @Inject internal constructor(
    @ApplicationContext private val context: Context,
    private val prefs: PrefsV2,
): FileDataSource {

    private val privateRecordDirectory: File? by lazy {
        getPrivateMusicStorageDir(context, AppConstants.RECORDS_DIR)
    }

    override fun getRecordingDir(): File? {
        return when (prefs.storageLocation) {
            StorageLocation.PUBLIC -> getPublicRecordingDir() ?: privateRecordDirectory
            // A picked folder gets a copy once the recording is finished, see copyToCustomFolder.
            StorageLocation.PRIVATE, StorageLocation.CUSTOM -> privateRecordDirectory
        }
    }

    override fun getRecordingFolderDocumentUri(): String? {
        return when (prefs.storageLocation) {
            StorageLocation.PRIVATE -> null
            StorageLocation.PUBLIC -> getPublicRecordingDir()?.let { dir ->
                val root = Environment.getExternalStorageDirectory().absolutePath
                val path = dir.absolutePath.removePrefix(root).removePrefix("/")
                DocumentsContract.buildDocumentUri(
                    "com.android.externalstorage.documents", "primary:$path"
                ).toString()
            }
            StorageLocation.CUSTOM -> prefs.customStorageTreeUri?.let { tree ->
                runCatching {
                    val treeUri = Uri.parse(tree)
                    DocumentsContract.buildDocumentUriUsingTree(
                        treeUri, DocumentsContract.getTreeDocumentId(treeUri)
                    ).toString()
                }.getOrNull()
            }
        }
    }

    override fun getPrivateRecordingDir(): File? {
        return privateRecordDirectory
    }

    override fun getPublicRecordingDir(): File? {
        // Since Android 11 an app may create files in the shared media folders through plain file
        // paths without any permission. Recordings is one of those folders only since Android 12.
        val parentName = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> Environment.DIRECTORY_RECORDINGS
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> Environment.DIRECTORY_MUSIC
            else -> return null
        }
        val dir = File(Environment.getExternalStoragePublicDirectory(parentName), PUBLIC_DIR_NAME)
        if (!dir.isDirectory && !dir.mkdirs()) {
            Timber.e("Failed to create public recording directory: ${dir.absolutePath}")
            return null
        }
        return dir
    }

    override fun copyToCustomFolder(file: File): Boolean {
        if (prefs.storageLocation != StorageLocation.CUSTOM) return true
        val treeUri = prefs.customStorageTreeUri?.let { Uri.parse(it) } ?: return false
        return try {
            val resolver = context.contentResolver
            val folderUri = DocumentsContract.buildDocumentUriUsingTree(
                treeUri, DocumentsContract.getTreeDocumentId(treeUri)
            )
            val mimeType = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension)
                ?: "application/octet-stream"
            val target = DocumentsContract.createDocument(resolver, folderUri, mimeType, file.name)
                ?: return false
            val output = resolver.openOutputStream(target) ?: return false
            output.use { out -> file.inputStream().use { it.copyTo(out) } }
            true
        } catch (e: Exception) {
            Timber.e(e, "Failed to copy ${file.name} to the picked folder")
            false
        }
    }

    override fun renameInCustomFolder(file: File, oldFileName: String): Boolean {
        val treeUri = prefs.customStorageTreeUri?.let { Uri.parse(it) } ?: return true
        val newFileName = file.name
        if (oldFileName == newFileName) return true
        return try {
            val children = listPickedFolder(treeUri)
            // The copy is byte for byte the same as the app's own file, so its size must match:
            // another file that only happens to share the name is left alone.
            val copyId = children.firstOrNull {
                it.name == oldFileName && it.size == file.length()
            }?.id
            val newNameTaken = children.any { it.name == newFileName }
            val id = copyId ?: return true // No copy in the picked folder: nothing to rename.
            if (newNameTaken) {
                Timber.e("Not renaming the copy of $oldFileName: $newFileName already exists in the picked folder")
                return false
            }
            val copyUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id)
            DocumentsContract.renameDocument(context.contentResolver, copyUri, newFileName) != null
        } catch (e: Exception) {
            Timber.e(e, "Failed to rename the copy of $oldFileName in the picked folder")
            false
        }
    }

    override fun findCustomFolderRenames(files: List<File>, includeDeclined: Boolean): List<CopyRename> {
        val treeUri = prefs.customStorageTreeUri?.let { Uri.parse(it) } ?: return emptyList()
        val children = try {
            listPickedFolder(treeUri)
        } catch (e: Exception) {
            Timber.e(e, "Failed to list the picked folder")
            return emptyList()
        }
        val namesInFolder = children.map { it.name }.toSet()
        // A copy that already carries some recording's name belongs to that recording.
        val recordFileNames = files.map { it.name }.toSet()
        val declined = if (includeDeclined) emptySet() else prefs.declinedCopyRenames
        val claimedCopies = mutableSetOf<String>()
        val sure = mutableListOf<CopyRename>()
        val unsure = mutableListOf<CopyRename>()
        for (file in files) {
            if (file.name in namesInFolder || !file.isFile) continue
            val size = file.length()
            val sameSize = children.filter { child ->
                child.size == size &&
                    child.name !in recordFileNames &&
                    child.name.substringAfterLast('.', "") == file.extension
            }
            // Renaming a recording in the app usually keeps the old name and adds a space, "-"
            // or "_" and more text after it, so the copy's old name is the start of the new one.
            val byName = sameSize.filter { isNameExtendedBy(it.name, file.name) }
            val copy = byName.singleOrNull() ?: sameSize.singleOrNull() ?: continue
            if (!claimedCopies.add(copy.id)) continue
            val rename = CopyRename(
                copyUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, copy.id).toString(),
                currentName = copy.name,
                newName = file.name,
                isSure = byName.size == 1,
            )
            if (rename.key in declined) continue
            if (rename.isSure) sure.add(rename) else unsure.add(rename)
        }
        return sure + unsure
    }

    override fun renameCustomFolderCopy(rename: CopyRename): Boolean {
        return try {
            DocumentsContract.renameDocument(
                context.contentResolver, Uri.parse(rename.copyUri), rename.newName
            ) != null
        } catch (e: Exception) {
            Timber.e(e, "Failed to rename the copy ${rename.currentName} in the picked folder")
            false
        }
    }

    private class PickedFolderFile(val id: String, val name: String, val size: Long?)

    private fun listPickedFolder(treeUri: Uri): List<PickedFolderFile> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
            treeUri, DocumentsContract.getTreeDocumentId(treeUri)
        )
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_SIZE,
        )
        val result = mutableListOf<PickedFolderFile>()
        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val name = cursor.getString(1) ?: continue
                result.add(PickedFolderFile(
                    id = cursor.getString(0),
                    name = name,
                    size = if (cursor.isNull(2)) null else cursor.getLong(2),
                ))
            }
        }
        return result
    }

    override fun createRecordFile(fileName: String): File {
        val recordFile = getRecordingDir()?.let {
            try {
                createFile(it, fileName)
            } catch (e: IOException) {
                Timber.e(e, "Failed to create record file with name: $fileName in directory: ${it.absolutePath}")
                throw CantCreateFileException()
            }
        }
        if (recordFile != null) {
            return recordFile
        }
        throw CantCreateFileException()
    }

    override fun deleteRecordFile(path: String): Boolean {
        return deleteFileAndChildren(File(path))
    }

    override fun markAsRecordDeleted(path: String): String? {
        return markFileAsDeleted(File(path))?.absolutePath
    }

    override fun unmarkRecordAsDeleted(path: String): String? {
        return unmarkFileAsDeleted(File(path))?.absolutePath
    }

    override fun renameFile(path: String, newName: String): File? {
        return renameFileWithExtension(File(path), newName)
    }

    @SuppressLint("UsableSpace")
    override fun getAvailableSpace(): Long {
        return getRecordingDir()?.usableSpace ?: 0
    }

    override fun requestSystemMoreMemory(context: Context, file: File, requiredSpace: Long) {
        requestAllocateSpace(context, file, requiredSpace)
    }
}

/**
 * True when [newName] is [oldName] with more text added at the end of the name, after a space,
 * "-" or "_", and the same extension: "2026-11-02 20.12.15.m4a" and "2026-11-02 20.12.15 home.m4a".
 */
internal fun isNameExtendedBy(oldName: String, newName: String): Boolean {
    val oldExt = oldName.substringAfterLast('.', "")
    val newExt = newName.substringAfterLast('.', "")
    if (oldExt != newExt) return false
    val oldBase = oldName.substringBeforeLast('.')
    val newBase = newName.substringBeforeLast('.')
    return oldBase.isNotEmpty() &&
        newBase.length > oldBase.length &&
        newBase.startsWith(oldBase) &&
        newBase[oldBase.length] in " -_"
}
