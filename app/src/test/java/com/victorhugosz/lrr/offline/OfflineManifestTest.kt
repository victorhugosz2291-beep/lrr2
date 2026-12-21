package com.victorhugosz.lrr.offline

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineManifestTest {
    @Test
    fun manifestDoesNotRequestInternetPermission() {
        val candidates = listOf(
            File("app/src/main/AndroidManifest.xml"),
            File("src/main/AndroidManifest.xml"),
        )
        val manifest = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("AndroidManifest.xml not found")
        val text = manifest.readText()

        assertFalse(text.contains("android.permission.INTERNET"))
        assertFalse(text.contains("android.permission.ACCESS_NETWORK_STATE"))
        assertTrue(text.contains("android:name=\".LrrApplication\""))
    }
}
