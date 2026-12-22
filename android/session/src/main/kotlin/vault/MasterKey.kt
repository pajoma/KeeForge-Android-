package vault

import vault.kdbx.sha256

/** The composite key: a digest of the password and key file, never the password itself. */
class MasterKey private constructor(private val bytes: ByteArray) {
    /** A copy, for storing under a device-bound key. The caller wipes it. */
    fun toBytes(): ByteArray = bytes.copyOf()

    fun wipe() = bytes.fill(0)

    override fun toString() = "MasterKey"

    companion object {
        /** An empty password contributes nothing, as in KeePass. Throws [InvalidKeyFileException] for a damaged key file. */
        fun of(password: String, keyFile: ByteArray? = null): MasterKey {
            val hash = if (password.isEmpty()) ByteArray(0) else sha256(password.toByteArray())
            val fileKey = keyFile?.let(KeyFile::key) ?: ByteArray(0)
            return MasterKey(sha256(hash, fileKey)).also {
                hash.fill(0)
                fileKey.fill(0)
            }
        }

        /** Restores what [toBytes] returned. */
        fun fromBytes(bytes: ByteArray): MasterKey {
            require(bytes.size == 32) { "A master key has 32 bytes" }
            return MasterKey(bytes.copyOf())
        }
    }
}
