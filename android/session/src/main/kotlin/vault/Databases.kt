package vault

import vault.kdbx.Container
import vault.kdbx.DatabaseXml
import vault.kdbx.KdbxException

object Databases {
    /** Decrypts and reads a database. Takes as long as its key derivation: never call it on the main thread. */
    fun open(
        file: ByteArray,
        key: MasterKey,
        kdfLimits: KdfLimits = KdfLimits(),
        argon2: Argon2 = Argon2.Portable,
    ): OpenResult {
        val composite = key.toBytes()
        return try {
            val payload = Container.read(file, composite, kdfLimits, argon2)
            val document = DatabaseXml.read(payload)
            payload.xml.fill(0)
            OpenResult.Opened(DatabaseSession(document))
        } catch (error: KdbxException) {
            OpenResult.Failed(OpenFailure(kind(error), error.message.orEmpty()))
        } finally {
            composite.fill(0)
        }
    }

    private fun kind(error: KdbxException) = when (error) {
        is KdbxException.NotKdbx -> OpenFailure.Kind.NotAKeePassDatabase
        is KdbxException.WrongKey -> OpenFailure.Kind.WrongCredentials
        is KdbxException.Unsupported -> OpenFailure.Kind.UnsupportedFormat
        is KdbxException.KdfTooDemanding -> OpenFailure.Kind.KeyDerivationTooDemanding
        is KdbxException.Damaged -> OpenFailure.Kind.DamagedFile
    }
}
