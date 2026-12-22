package com.omarzarifa.homelens

import com.omarzarifa.homelens.data.local.PreferencesManager
import com.omarzarifa.homelens.util.FileHashUtil
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class CoreHelpersTest {
    @Test
    fun sha256HexMatchesKnownDigest() {
        val temp = File.createTempFile("homelens_hash_", ".bin")
        try {
            temp.writeBytes("homelens-lossless".toByteArray(Charsets.UTF_8))
            assertEquals(
                "8fbe51af6814cf887f332512539b195fdef7ac6a680a1412d04e976b2a6dea0c",
                FileHashUtil.sha256Hex(temp),
            )
        } finally {
            temp.delete()
        }
    }

    @Test
    fun normalizeBaseUrlAddsSchemeAndTrailingSlash() {
        assertEquals(
            "http://192.168.1.50:8080/",
            PreferencesManager.normalizeBaseUrl("192.168.1.50:8080"),
        )
        assertEquals(
            "https://home.example.ts.net/",
            PreferencesManager.normalizeBaseUrl("https://home.example.ts.net///"),
        )
    }
}
