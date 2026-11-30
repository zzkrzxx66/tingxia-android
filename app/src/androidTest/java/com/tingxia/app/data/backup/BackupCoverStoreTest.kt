package com.tingxia.app.data.backup

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class BackupCoverStoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    @Test fun privateCoverIsPortableAndRepeatedRestoreDoesNotDuplicateFiles() {
        val store = BackupCoverStore(context)
        val source = File(context.filesDir, "covers/test-backup-cover.png")
        val created = mutableListOf<File>()
        try {
            source.parentFile!!.mkdirs()
            Bitmap.createBitmap(1000, 1500, Bitmap.Config.ARGB_8888).let { bitmap ->
                source.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }; bitmap.recycle()
            }
            val encoded = store.export(source.path)!!
            source.delete()
            val restored = store.restore(encoded, created)
            assertTrue(File(restored).isFile)
            assertEquals(restored, store.restore(encoded, created))
            assertEquals(1, created.size)
            val image = android.graphics.BitmapFactory.decodeFile(restored)
            assertTrue(image.height <= 512); image.recycle()
        } finally { source.delete(); created.forEach { it.delete() } }
    }
    @Test fun rejectsCorruptOrOversizedImagesAndDoesNotReadOutsidePrivateCoverFolder() {
        val store = BackupCoverStore(context)
        assertNull(store.export(File(context.filesDir, "preferences.xml").path))
        assertTrue(runCatching { store.validate("invalid data") }.isFailure)
        assertTrue(runCatching { store.validate("x".repeat(400000)) }.isFailure)
    }
}
