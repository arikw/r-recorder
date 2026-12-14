package com.dimowner.audiorecorder.v2.data.model

import android.os.Parcelable
import kotlinx.parcelize.IgnoredOnParcel
import kotlinx.parcelize.Parcelize

/**
 * A suggestion to rename a copy in the folder picked by the user so that it carries its
 * recording's name again. Made for copies left with an old name by renames done before
 * the app renamed copies too.
 */
@Parcelize
data class CopyRename(
    /** Content Uri of the copy in the picked folder. */
    val copyUri: String,
    /** The copy's name now. */
    val currentName: String,
    /** The recording's file name, which the copy would get. */
    val newName: String,
    /**
     * True when the copy's name is the start of the recording's name, followed by a space,
     * "-" or "_". False when only the size matches, so the user should listen to it first.
     */
    val isSure: Boolean,
) : Parcelable {
    /** Identifies this suggestion when the user declined it. */
    @IgnoredOnParcel
    val key: String get() = "$currentName\n$newName"
}
