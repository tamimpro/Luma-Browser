package com.example.watchmovie.data

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import kotlin.math.min

/**
 * App-private, seekable encrypted vault for Watch Movie offline videos.
 *
 * Files live strictly inside `filesDir/watch_offline/` alongside `.nomedia`
 * using the `.lumaoff` container format:
 * - Bytes 0..7:  ASCII magic "LUMAOFF1"
 * - Bytes 8..15: Per-file random 8-byte nonce/salt
 * - Bytes 16..N: AES-128-CTR encrypted video stream (block-addressed by byte offset)
 *
 * Because CTR mode is symmetric and seekable to any byte offset in O(1),
 * downloads can append/resume directly and ExoPlayer can seek instantaneously
 * with zero temporary plaintext files on disk. Files cannot be played by any
 * external player or gallery app.
 */
object LumaOfflineVault {
    const val VAULT_EXTENSION = "lumaoff"
    const val HEADER_SIZE = 16
    private const val VAULT_KEY_FILE = ".vault_key"
    private val MAGIC = "LUMAOFF1".toByteArray(Charsets.US_ASCII)
    private val secureRandom = SecureRandom()

    fun ensureNoMediaAndKey(offlineRootDir: File): ByteArray {
        offlineRootDir.mkdirs()
        runCatching {
            val noMedia = File(offlineRootDir, ".nomedia")
            if (!noMedia.exists()) noMedia.createNewFile()
        }
        val thumbsDir = File(offlineRootDir, WatchOfflinePolicy.THUMBS_DIR_NAME).apply { mkdirs() }
        runCatching {
            val noMediaThumbs = File(thumbsDir, ".nomedia")
            if (!noMediaThumbs.exists()) noMediaThumbs.createNewFile()
        }
        val keyFile = File(offlineRootDir, VAULT_KEY_FILE)
        synchronized(this) {
            if (keyFile.exists() && keyFile.length() == 16L) {
                return keyFile.readBytes()
            }
            val key = ByteArray(16)
            secureRandom.nextBytes(key)
            keyFile.writeBytes(key)
            return key
        }
    }

    fun buildVaultHeader(salt: ByteArray = randomSalt()): ByteArray {
        require(salt.size == 8) { "Salt must be 8 bytes" }
        val header = ByteArray(HEADER_SIZE)
        System.arraycopy(MAGIC, 0, header, 0, MAGIC.size)
        System.arraycopy(salt, 0, header, MAGIC.size, salt.size)
        return header
    }

    fun randomSalt(): ByteArray = ByteArray(8).also { secureRandom.nextBytes(it) }

    fun readSaltIfVaultFile(file: File): ByteArray? {
        if (!file.exists() || !file.isFile || file.length() < HEADER_SIZE) return null
        return runCatching {
            val header = ByteArray(HEADER_SIZE)
            RandomAccessFile(file, "r").use { raf ->
                raf.readFully(header)
            }
            if (hasVaultMagic(header)) {
                header.copyOfRange(MAGIC.size, HEADER_SIZE)
            } else {
                null
            }
        }.getOrNull()
    }

    fun hasVaultMagic(header: ByteArray): Boolean {
        if (header.size < HEADER_SIZE) return false
        for (i in MAGIC.indices) {
            if (header[i] != MAGIC[i]) return false
        }
        return true
    }

    fun deriveFileKey(masterKey: ByteArray, salt: ByteArray): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(masterKey)
        md.update(salt)
        return md.digest().copyOfRange(0, 16)
    }

    /**
     * Encrypts or decrypts [length] bytes in-place inside [buffer] starting at [bufferOffset],
     * corresponding to plaintext stream position [plainOffset].
     */
    fun xorCtr(
        fileKey: ByteArray,
        salt: ByteArray,
        plainOffset: Long,
        buffer: ByteArray,
        bufferOffset: Int,
        length: Int
    ) {
        if (length <= 0) return
        val cipher = Cipher.getInstance("AES/ECB/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(fileKey, "AES"))

        val counterBlock = ByteArray(16)
        val keystream = ByteArray(16)
        var currentOffset = plainOffset
        var remaining = length
        var posInBuf = bufferOffset
        var lastBlockIdx = -1L

        while (remaining > 0) {
            val blockIdx = currentOffset ushr 4
            val offsetInBlock = (currentOffset and 0x0FL).toInt()
            if (blockIdx != lastBlockIdx) {
                System.arraycopy(salt, 0, counterBlock, 0, 8)
                ByteBuffer.wrap(counterBlock, 8, 8).putLong(blockIdx)
                cipher.doFinal(counterBlock, 0, 16, keystream, 0)
                lastBlockIdx = blockIdx
            }
            val chunk = min(remaining, 16 - offsetInBlock)
            for (i in 0 until chunk) {
                buffer[posInBuf + i] = (buffer[posInBuf + i].toInt() xor keystream[offsetInBlock + i].toInt()).toByte()
            }
            posInBuf += chunk
            currentOffset += chunk
            remaining -= chunk
        }
    }

    fun isPlayableVaultFile(file: File): Boolean {
        if (!file.exists() || !file.isFile) return false
        val salt = readSaltIfVaultFile(file)
        return if (salt != null) {
            file.length() > HEADER_SIZE.toLong()
        } else {
            // Legacy unencrypted file saved before vault format was enabled.
            file.length() > 0L
        }
    }
}

/**
 * Seekable Media3 DataSource that decrypts `.lumaoff` vault files on the fly
 * (and passes legacy unencrypted local files through unchanged).
 */
@OptIn(UnstableApi::class)
class LumaOfflineDataSource(
    private val offlineRootDir: File
) : BaseDataSource(/* isNetwork = */ false) {

    class Factory(private val offlineRootDir: File) : DataSource.Factory {
        override fun createDataSource(): DataSource = LumaOfflineDataSource(offlineRootDir)
    }

    private var raf: RandomAccessFile? = null
    private var currentUri: Uri? = null
    private var bytesRemaining: Long = 0L
    private var opened: Boolean = false

    private var isEncryptedVault: Boolean = false
    private var fileKey: ByteArray? = null
    private var salt: ByteArray? = null
    private var plainReadOffset: Long = 0L

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        val uri = dataSpec.uri
        currentUri = uri
        val rawPath = uri.path ?: throw IOException("Missing offline file path")
        val targetFile = File(rawPath)
        val rootCanonical = offlineRootDir.canonicalFile
        val targetCanonical = targetFile.canonicalFile
        if (!targetCanonical.path.startsWith(rootCanonical.path + File.separator)) {
            throw IOException("Blocked access outside private offline vault")
        }
        if (!targetCanonical.isFile) {
            throw IOException("Offline file not found")
        }

        val handle = RandomAccessFile(targetCanonical, "r")
        raf = handle
        val totalDiskLen = handle.length()
        val detectedSalt = if (totalDiskLen >= LumaOfflineVault.HEADER_SIZE) {
            val header = ByteArray(LumaOfflineVault.HEADER_SIZE)
            handle.seek(0L)
            handle.readFully(header)
            if (LumaOfflineVault.hasVaultMagic(header)) header.copyOfRange(8, 16) else null
        } else {
            null
        }

        val payloadLen: Long
        if (detectedSalt != null) {
            isEncryptedVault = true
            salt = detectedSalt
            val master = LumaOfflineVault.ensureNoMediaAndKey(offlineRootDir)
            fileKey = LumaOfflineVault.deriveFileKey(master, detectedSalt)
            payloadLen = (totalDiskLen - LumaOfflineVault.HEADER_SIZE).coerceAtLeast(0L)
            plainReadOffset = dataSpec.position.coerceAtLeast(0L)
            if (plainReadOffset > payloadLen) {
                throw IOException("Seek position beyond end of offline file")
            }
            handle.seek(LumaOfflineVault.HEADER_SIZE + plainReadOffset)
        } else {
            isEncryptedVault = false
            salt = null
            fileKey = null
            payloadLen = totalDiskLen
            plainReadOffset = dataSpec.position.coerceAtLeast(0L)
            if (plainReadOffset > payloadLen) {
                throw IOException("Seek position beyond end of offline file")
            }
            handle.seek(plainReadOffset)
        }

        bytesRemaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
            min(dataSpec.length, payloadLen - plainReadOffset)
        } else {
            payloadLen - plainReadOffset
        }
        opened = true
        transferStarted(dataSpec)
        return bytesRemaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        val handle = raf ?: return C.RESULT_END_OF_INPUT
        val toRead = min(length.toLong(), bytesRemaining).toInt()
        val read = handle.read(buffer, offset, toRead)
        if (read == -1) return C.RESULT_END_OF_INPUT

        if (isEncryptedVault) {
            val k = fileKey
            val s = salt
            if (k != null && s != null) {
                LumaOfflineVault.xorCtr(k, s, plainReadOffset, buffer, offset, read)
            }
        }
        plainReadOffset += read
        bytesRemaining -= read
        bytesTransferred(read)
        return read
    }

    override fun getUri(): Uri? = currentUri

    override fun close() {
        currentUri = null
        try {
            raf?.close()
        } finally {
            raf = null
            fileKey = null
            salt = null
            if (opened) {
                opened = false
                transferEnded()
            }
        }
    }
}
