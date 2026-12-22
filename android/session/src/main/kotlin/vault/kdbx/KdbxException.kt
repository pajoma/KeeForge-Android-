package vault.kdbx

/** Why a file did not open. Messages carry format facts only, never file contents or keys. */
internal sealed class KdbxException(message: String) : Exception(message) {
    class NotKdbx : KdbxException("Not a KDBX file")
    class WrongKey(message: String) : KdbxException(message)
    class Damaged(message: String) : KdbxException(message)
    class Unsupported(message: String) : KdbxException(message)
    class KdfTooDemanding(message: String) : KdbxException(message)
}
