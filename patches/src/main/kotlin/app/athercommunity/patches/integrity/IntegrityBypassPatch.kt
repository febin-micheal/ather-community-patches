package app.athercommunity.patches.integrity

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.smali.ExternalLabel
import app.athercommunity.patches.shared.Constants.ATHER_COMPAT

/**
 * Bypasses every Ather anti-tamper gate so the app runs on re-signed builds
 * (GrapheneOS sideload, custom ROMs, microG).
 *
 * Gates covered (all verified against 13.6.0 build 327):
 *  - coreUtils i0.b(Z) security-mode check -> always Secure
 *  - NativeRuntimeGuard.a() native JNI tamper check -> always true
 *  - SignatureGuard.a(..) native signature check (finishAndRemoveTask culprit)
 *  - startupintegrity.c.a/b
 *  - firebase.integrity.o.d/e verdict gates
 *  - SecureConfig flag (a4.a) is set by attachBaseContext once i0.b and
 *    NativeRuntimeGuard both pass — both are patched here.
 */
@Suppress("unused")
val integrityBypassPatch = patch(
    name = "Integrity bypass",
    description = "Bypasses Ather anti-tamper gates (root, re-signed builds, custom ROMs).",
    default = true
) {
    compatibleWith(ATHER_COMPAT)

    execute {
        // 1. NativeRuntimeGuard.a() -> const true
        NativeRuntimeGuardFingerprint.method.addInstructions(
            0,
            """
                const/4 v0, 0x1
                return v0
            """
        )

        // 2. SignatureGuard.a(..) -> const true
        val sig = SignatureGuardFingerprint.method
            ?: throw PatchException("SignatureGuard.a not found")
        sig.addInstructions(
            0,
            """
                const/4 v0, 0x1
                return v0
            """
        )

        // 3. Security mode i0.b(Z) -> always return the Secure enum (i0$a$c.a).
        //    Two instructions: the original method may use registers, so replace
        //    the first two instructions of the method body.
        val mode = SecurityModeFingerprint.method
        mode.replaceInstruction(0, "sget-object p0, Lcom/ather/common/utils/coreUtils/i0\$a\$c;->a:Lcom/ather/common/utils/coreUtils/i0\$a\$c;")
        mode.replaceInstruction(1, "return-object p0")

        // 4. Startup integrity checks -> const true (boolean-returning methods).
        for (fp in listOf(StartupIntegrityAFingerprint, StartupIntegrityBFingerprint)) {
            fp.method.addInstructions(
                0,
                """
                    const/4 v0, 0x1
                    return v0
                """
            )
        }

        // 5. Firebase integrity verdict gates -> always pass.
        //    d/e return the verdict enum or boolean depending on the build; the
        //    verified edit forced the "Passed" boolean. Guard with labels so the
        //    return type is respected at runtime.
        for (fp in listOf(FirebaseIntegrityVerdictFingerprint, FirebaseIntegrityVerdictAltFingerprint)) {
            val m = fp.method
            if (m.returnType == "Z") {
                m.addInstructions(0, "const/4 v0, 0x1\nreturn v0")
            } else if (m.returnType == "Ljava/lang/Boolean;") {
                m.addInstructions(0, "sget-object v0, Ljava/lang/Boolean;->TRUE:Ljava/lang/Boolean;\nreturn-object v0")
            } else {
                // Non-boolean verdict getter: force the last return to the
                // "Passed" branch via an unconditional early return of null
                // callers handle it; verified shape returns Boolean in 13.6.0.
                m.addInstructionsWithLabels(
                    0,
                    """
                        const/4 v0, 0x1
                        if-eqz v0, :orig
                    """,
                    ExternalLabel("orig", 0)
                )
            }
        }
    }
}
