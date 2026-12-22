package vault

sealed interface OpenResult {
    class Opened(val session: DatabaseSession) : OpenResult
    class Failed(val failure: OpenFailure) : OpenResult
}

/** Why a database did not open. [detail] holds format facts only and is safe to share. */
data class OpenFailure(val kind: Kind, val detail: String) {
    enum class Kind {
        WrongCredentials,
        NotAKeePassDatabase,
        UnsupportedFormat,
        KeyDerivationTooDemanding,
        DamagedFile,
    }
}
