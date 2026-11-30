package com.tingxia.app.data.backup

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/** Portable thumbnails; local paths from a backup never become filesystem destinations. */
@Singleton
class BackupCoverStore @Inject constructor(@ApplicationContext context: Context) {
    private val directory = File(context.filesDir, "covers")

    fun export(path: String?): String? {
        if (path == null || path.startsWith("http") || path.startsWith("content:")) return null
        val source = File(path.removePrefix("file://")).canonicalFile
        if (!source.toPath().startsWith(directory.canonicalFile.toPath())) return null
        require(source.isFile) { "私有封面已丢失，请重新选择封面或关闭封面归档" }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(source.path, bounds)
        val options = sampled(bounds)
        val bitmap = BitmapFactory.decodeFile(source.path, options) ?: error("无法读取私有封面")
        return Base64.encodeToString(compress(bitmap), Base64.NO_WRAP)
    }

    private fun sampled(bounds: BitmapFactory.Options): BitmapFactory.Options {
        require(bounds.outWidth in 1..32768 && bounds.outHeight in 1..32768) { "备份封面尺寸无效" }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 512) sample *= 2
        return BitmapFactory.Options().apply { inSampleSize = sample }
    }

    private fun compress(bitmap: Bitmap): ByteArray = try {
        ByteArrayOutputStream().use { output ->
            check(bitmap.compress(Bitmap.CompressFormat.JPEG, 85, output)) { "封面转换失败" }
            output.toByteArray().also { require(it.size <= MAX_BYTES) { "备份封面过大" } }
        }
    } finally { bitmap.recycle() }

    private fun decode(encoded: String): ByteArray {
        require(encoded.length <= MAX_BYTES * 4 / 3 + 4) { "备份封面过大" }
        val bytes = Base64.decode(encoded, Base64.DEFAULT)
        require(bytes.size <= MAX_BYTES) { "备份封面过大" }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        return compress(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, sampled(bounds)) ?: error("备份封面损坏"))
    }

    fun validate(encoded: String) { decode(encoded) }

    /** Return only files newly created by this operation so a failed transaction can clean them up. */
    fun restore(encoded: String, created: MutableList<File>): String {
        val bytes = decode(encoded)
        check(directory.exists() || directory.mkdirs()) { "无法保存备份封面" }
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val target = File(directory, "restored_$digest.jpg")
        if (!target.exists()) {
            created += target
            android.util.AtomicFile(target).let { file ->
                val output = file.startWrite()
                try { output.write(bytes); file.finishWrite(output) }
                catch (error: Exception) { file.failWrite(output); throw error }
            }
        }
        return target.path
    }

    companion object { private const val MAX_BYTES = 256 * 1024 }
}
