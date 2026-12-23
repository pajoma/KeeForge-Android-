package vault.app

import com.lambdapioneer.argon2kt.Argon2Exception
import com.lambdapioneer.argon2kt.Argon2Kt
import com.lambdapioneer.argon2kt.Argon2Mode
import com.lambdapioneer.argon2kt.Argon2Version
import vault.Argon2

/** The reference C implementation; several times faster than the portable one. */
object NativeArgon2 : Argon2 {
    private val native by lazy { Argon2Kt() }

    override fun hash(
        key: ByteArray,
        salt: ByteArray,
        isId: Boolean,
        version: Int,
        iterations: Int,
        memoryKiB: Int,
        parallelism: Int,
    ): ByteArray = try {
        native.hash(
            mode = if (isId) Argon2Mode.ARGON2_ID else Argon2Mode.ARGON2_D,
            password = key,
            salt = salt,
            tCostInIterations = iterations,
            mCostInKibibyte = memoryKiB,
            parallelism = parallelism,
            hashLengthInBytes = 32,
            version = if (version == 0x10) Argon2Version.V10 else Argon2Version.V13,
        ).rawHashAsByteArray()
    } catch (error: Argon2Exception) {
        // The core has checked every parameter, which leaves a failed allocation.
        throw OutOfMemoryError(error.message)
    }
}
