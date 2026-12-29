package com.tingxia.app.update

import java.io.File
import java.security.MessageDigest
import org.junit.Assert.*
import org.junit.Test

class UpdateDigestTest {
    @Test fun sameVersionIsInsufficientIfTheCachedFileChangesOrDisappears() {
        val file = File.createTempFile("update", ".apk")
        try {
            file.writeText("fixture")
            val expected = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02X".format(it) }
            assertFalse(matchesUpdateDigest(file, null))
            assertTrue(matchesUpdateDigest(file, expected))
            file.writeText("changed")
            assertFalse(matchesUpdateDigest(file, expected))
            assertTrue(file.delete())
            assertFalse(matchesUpdateDigest(file, expected))
        } finally { file.delete() }
    }
}
