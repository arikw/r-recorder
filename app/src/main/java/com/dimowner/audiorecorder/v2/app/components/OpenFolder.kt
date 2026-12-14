package com.dimowner.audiorecorder.v2.app.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.widget.Toast
import com.dimowner.audiorecorder.R

/** Opens a folder, given as a document Uri, in Android's Files app. */
fun openFolderInFiles(context: Context, folderUri: String) {
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(Uri.parse(folderUri), DocumentsContract.Document.MIME_TYPE_DIR)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, R.string.storage_open_folder_failed, Toast.LENGTH_SHORT).show()
    }
}
