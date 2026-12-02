package app.athercommunity.patches.integrity

import app.morphe.patcher.Fingerprint

/**
 * CoreUtils `i0.b(Z)`: returns the security mode enum (Secure / DeveloperOptionsEnabled /
 * Compromised). The app treats everything but `i0$a$c` (Secure) as a tampered device.
 */
object SecurityModeFingerprint : Fingerprint(
    definingClass = "Lcom/ather/common/utils/coreUtils/i0;",
    name = "b"
)

/**
 * `NativeRuntimeGuard.a()Z` — native JNI check from libatherguard.so.
 * Returns true when "no tampering" is detected.
 */
object NativeRuntimeGuardFingerprint : Fingerprint(
    definingClass = "Lcom/ather/common/security/NativeRuntimeGuard;",
    name = "a"
)

/**
 * `SignatureGuard.a(..)` — native signature check that silently closes the app
 * (finishAndRemoveTask) when the APK is re-signed. The class name carries the
 * "SignatureGuard" string even in the obfuscated build.
 */
object SignatureGuardFingerprint : Fingerprint(
    custom = { method, classDef ->
        classDef.type.contains("SignatureGuard") && method.name == "a" && method.returnType == "Z"
    }
)

/**
 * Firebase integrity verdict gate methods (firebase.integrity.o.d / o.e).
 */
object FirebaseIntegrityVerdictFingerprint : Fingerprint(
    definingClass = "Lcom/ather/firebase/integrity/o;",
    name = "d"
)

object FirebaseIntegrityVerdictAltFingerprint : Fingerprint(
    definingClass = "Lcom/ather/firebase/integrity/o;",
    name = "e"
)

/**
 * Startup integrity checks (`com.athermobileapp.startupintegrity.c.a` / `c.b`).
 */
object StartupIntegrityAFingerprint : Fingerprint(
    definingClass = "Lcom/athermobileapp/startupintegrity/c;",
    name = "a"
)

object StartupIntegrityBFingerprint : Fingerprint(
    definingClass = "Lcom/athermobileapp/startupintegrity/c;",
    name = "b"
)
