package com.dimowner.audiorecorder.v2.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CopyRenameNameTest {

    @Test
    fun name_extended_after_space_dash_or_underscore() {
        assertTrue(isNameExtendedBy("2026-11-02 20.12.15.m4a", "2026-11-02 20.12.15 at home.m4a"))
        assertTrue(isNameExtendedBy("2026-12-10 18.43.24.m4a", "2026-12-10 18.43.24 - walk.m4a"))
        assertTrue(isNameExtendedBy("2026-11-02 15.10.58.m4a", "2026-11-02 15.10.58_1.m4a"))
    }

    @Test
    fun not_extended_without_separator_or_with_other_changes() {
        // "Record-1" is not the start of "Record-14".
        assertFalse(isNameExtendedBy("Record-1.m4a", "Record-14 home.m4a"))
        assertFalse(isNameExtendedBy("Record-1.m4a", "Record-1home.m4a"))
        assertFalse(isNameExtendedBy("Record-1.m4a", "Record-1.m4a"))
        assertFalse(isNameExtendedBy("Record-1.wav", "Record-1 home.m4a"))
        assertFalse(isNameExtendedBy("20261029-222000 park.m4a", "20261029-221500 park.m4a"))
    }
}
