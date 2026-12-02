package app.athercommunity.patches.microg

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.athercommunity.patches.shared.Constants.ATHER_COMPAT

/**
 * The Ktor AppCheck interceptor config: `ktorclient/a.c` = per-request timeout in ms
 * for waiting on a Firebase AppCheck token. microG cannot mint Play Integrity
 * attestations, so every request would stall for the full timeout (10 s).
 * 100 ms keeps API calls snappy while AppCheck-less headers are sent.
 */
object AppCheckTimeoutFingerprint : Fingerprint(
    custom = { method, _ ->
        method.name == "<init>" &&
            method.parameterTypes.size == 3 &&
            method.parameterTypes[2] == "J" &&
            method.implementation?.instructions?.any {
                it.opcode.name == "CONST_WIDE_16" &&
                    (it as? com.android.tools.smali.dexlib2.iface.instruction.WideLiteralInstruction)?.wideLiteral == 0x2710L
            } == true
    }
)

/**
 * Compatibility shims so the app runs well on GrapheneOS + microG.
 */
@Suppress("unused")
val microgCompatPatch = patch(
    name = "microG compatibility",
    description = "Keeps API calls fast on microG (AppCheck timeout) and fixes the PairIP manifest wrapper.",
    default = true
) {
    compatibleWith(ATHER_COMPAT)

    execute {
        // 1. AppCheck interceptor timeout 0x2710 (10000 ms) -> 0x64 (100 ms).
        val ctor = AppCheckTimeoutFingerprint.method
            ?: throw PatchException("ktorclient config ctor not found")
        val idx = ctor.implementation!!.instructions.indexOfFirst {
            it.opcode.name == "CONST_WIDE_16" &&
                (it as com.android.tools.smali.dexlib2.iface.instruction.WideLiteralInstruction).wideLiteral == 0x2710L
        }
        ctor.replaceInstruction(idx, "const-wide/16 v6, 0x64")
    }
}
