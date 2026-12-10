package com.loopvid.tv.updater

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseVersionTest {
    @Test
    fun `newer patch release is detected`() {
        assertTrue(ReleaseVersion.isNewer("v1.0.9", "1.0.8"))
    }

    @Test
    fun `versions compare numerically rather than alphabetically`() {
        assertTrue(ReleaseVersion.isNewer("v1.0.10", "1.0.9"))
        assertTrue(ReleaseVersion.isNewer("2.0", "1.99.99"))
    }

    @Test
    fun `same older and malformed releases are not updates`() {
        assertFalse(ReleaseVersion.isNewer("v1.0.8", "1.0.8"))
        assertFalse(ReleaseVersion.isNewer("1.0.8.0", "1.0.8"))
        assertFalse(ReleaseVersion.isNewer("v1.0.7", "1.0.8"))
        assertFalse(ReleaseVersion.isNewer("not-a-version", "1.0.8"))
        assertFalse(ReleaseVersion.isNewer("v1.0.9-beta", "1.0.8"))
    }

    @Test
    fun `missing patch numbers compare as zero`() {
        assertTrue(ReleaseVersion.isNewer("1.0.1", "1.0"))
        assertFalse(ReleaseVersion.isNewer("1.0", "1.0.0"))
    }
}
