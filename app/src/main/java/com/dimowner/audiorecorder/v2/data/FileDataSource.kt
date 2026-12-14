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

import android.content.Context
import com.dimowner.audiorecorder.exception.CantCreateFileException
import com.dimowner.audiorecorder.v2.data.model.CopyRename
import java.io.File

interface FileDataSource {

    /** The folder new recordings are created in, following the storage location setting. */
    fun getRecordingDir(): File?

    /**
     * The shared Recordings/R-Recorder folder, created if needed, or null when this device
     * does not let the app write there without a storage permission (before Android 11).
     */
    fun getPublicRecordingDir(): File?

    /**
     * The folder new recordings end up in, as a document Uri Android's Files app can open, or
     * null for the app's own folder, which the Files app does not show.
     */
    fun getRecordingFolderDocumentUri(): String?

    /** The app's own folder under Android/data. */
    fun getPrivateRecordingDir(): File?

    /**
     * Copies a finished recording into the folder picked by the user, when the storage location
     * setting asks for one. Returns false when the copy was needed but failed.
     */
    fun copyToCustomFolder(file: File): Boolean

    /**
     * After a recording was renamed to [file], renames its copy in the picked folder too, if one
     * named [oldFileName] is there (whatever the current storage location setting, since a copy
     * made earlier stays there). Returns false when a copy was found but could not be renamed.
     */
    fun renameInCustomFolder(file: File, oldFileName: String): Boolean

    /**
     * Looks for copies in the picked folder left with an old name by renames made before the app
     * renamed copies too, and suggests new names for them. Changes nothing. [files] are the
     * recordings' own files. Suggestions the user declined before are left out, unless
     * [includeDeclined].
     */
    fun findCustomFolderRenames(files: List<File>, includeDeclined: Boolean = false): List<CopyRename>

    /** Renames a copy in the picked folder as suggested. Returns false when it failed. */
    fun renameCustomFolderCopy(rename: CopyRename): Boolean

    @Throws(CantCreateFileException::class)
    fun createRecordFile(fileName: String): File

    fun deleteRecordFile(path: String): Boolean

    @Deprecated("Not used anymore as redundant complexity logic")
    fun markAsRecordDeleted(path: String): String?

    @Deprecated("Not used anymore as redundant complexity logic")
    fun unmarkRecordAsDeleted(path: String): String?

    fun renameFile(path: String, newName: String): File?

    @Throws(IllegalArgumentException::class)
    fun getAvailableSpace(): Long

    fun requestSystemMoreMemory(context: Context, file: File, requiredSpace: Long)
}
