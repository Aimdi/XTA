package com.aimdi.xtanative.ui.chrome

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.x.http.OkHttpXHttp
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request

/** Only a versioned APK from this repository with GitHub's exact size and SHA-256 can be staged. */
class ApkAsset private constructor(val version: String, val url: String, val size: Long, private val sha256: String) {
    companion object {
        private val digest = Regex("sha256:([0-9a-f]{64})")

        internal fun from(tag: String, version: String, asset: J): ApkAsset? {
            if (tag != "v$version" && tag != "native-$version") return null
            val url = "https://github.com/${NativeUpdates.REPOSITORY}/releases/download/$tag/xta-native-$version.apk"
            if (asset["browser_download_url"].string != url) return null
            val size = asset["size"].long?.takeIf { it in 1L..128L * 1024 * 1024 } ?: return null
            val hash = digest.matchEntire(asset["digest"].string.orEmpty())?.groupValues?.get(1) ?: return null
            return ApkAsset(version, url, size, hash)
        }
    }

    /** Streaming keeps memory use constant and cancelling the dialog interrupts a blocked read. */
    internal suspend fun download(folder: File, verify: (File) -> Boolean, progress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        folder.mkdirs()
        // The installer can still be reading a previous file. Keep its URI unique until it expires.
        val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1)
        folder.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
        val file = File.createTempFile("xta-", ".apk", folder)
        val client = OkHttpXHttp.defaultClient.newBuilder().followSslRedirects(false).callTimeout(5, TimeUnit.MINUTES).build()
        val call = client.newCall(Request.Builder().url(url).build())
        val leaving = launch(start = CoroutineStart.UNDISPATCHED) {
            try { awaitCancellation() } finally { call.cancel() }
        }
        try {
            call.execute().use { response ->
                val body = response.body
                if (response.code != 200 || body == null) throw IOException()
                writeVerified(body.byteStream(), file) { ensureActive(); progress(it) }
            }
            ensureActive()
            if (!verify(file)) throw InvalidUpdate()
            file
        } catch (e: Exception) {
            file.delete()
            ensureActive()
            throw e
        } finally {
            leaving.cancel()
        }
    }

    @OptIn(ExperimentalStdlibApi::class)
    internal fun writeVerified(input: InputStream, file: File, progress: (Float) -> Unit) {
        val hash = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        var percent = -1L
        file.outputStream().use { output ->
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                if (total > size) throw InvalidUpdate()
                hash.update(buffer, 0, count)
                output.write(buffer, 0, count)
                if (total * 100 / size != percent) {
                    percent = total * 100 / size
                    progress(total.toFloat() / size)
                }
            }
        }
        if (total != size || hash.digest().toHexString() != sha256) throw InvalidUpdate()
    }
}

/** The archive must be an upgrade of this exact install, including every current signer. */
internal data class ApkIdentity<T>(val id: String, val version: String?, val code: Long, val signers: Set<T>) {
    fun accepts(update: ApkIdentity<T>, expectedVersion: String): Boolean =
        update.id == id && update.version == expectedVersion && update.code > code &&
            signers.isNotEmpty() && signers == update.signers
}

internal class InvalidUpdate : IOException()
