package app.athercommunity.patches.session

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.smali.ExternalLabel
import app.athercommunity.patches.shared.Constants.ATHER_COMPAT

private const val EDS = "Lcom/ather/common/datastore/serializers/EncryptedDataStoreKt;"

/** The c0.b(InputStream) call that reads the raw store bytes inside readFrom coroutines. */
object ReadBytesCallFingerprint : Fingerprint(
    custom = { method, _ ->
        method.definingClass == "Lcom/ather/common/datastore/serializers/UserSessionSerializer\$readFrom\$2;" &&
            method.name == "invokeSuspend" &&
            method.implementation?.instructions?.any { it.opcode.name == "INVOKE_STATIC" && (it as? com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction)?.reference.toString().contains("c0;->b(Ljava/io/InputStream;)[B") } == true
    }
)

object ConfigReadBytesCallFingerprint : Fingerprint(
    custom = { method, _ ->
        method.definingClass == "Lcom/ather/common/datastore/serializers/AtherConfigSessionSerializer\$readFrom\$2;" &&
            method.name == "invokeSuspend" &&
            method.implementation?.instructions?.any { it.opcode.name == "INVOKE_STATIC" && (it as? com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction)?.reference.toString().contains("c0;->b(Ljava/io/InputStream;)[B") } == true
    }
)

/** The `iput-object .. userSession` in the SessionManager constructor. */
object SessionCacheFieldFingerprint : Fingerprint(
    custom = { method, _ ->
        method.definingClass == "Lcom/ather/common/datastore/SessionManager;" &&
            method.name == "<init>" &&
            method.parameterTypes.size == 2 &&
            method.implementation?.instructions?.any { it.opcode.name == "IPUT_OBJECT" && (it as? com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction)?.reference.toString().contains("SessionManager;->userSession:") } == true
    }
)

/** `json.b(serializer, t)` inside UserSessionSerializer$writeTo$2 — the serialized session JSON. */
object SessionWriteSerializeFingerprint : Fingerprint(
    custom = { method, _ ->
        method.definingClass == "Lcom/ather/common/datastore/serializers/UserSessionSerializer\$writeTo\$2;" &&
            method.implementation?.instructions?.any { (it as? com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction)?.reference.toString().contains("json/c;->b(Lkotlinx/serialization/j;Ljava/lang/Object;)Ljava/lang/String;") } == true
    }
)

/** Same, inside AtherConfigSessionSerializer$writeTo$2. */
object ConfigWriteSerializeFingerprint : Fingerprint(
    custom = { method, _ ->
        method.definingClass == "Lcom/ather/common/datastore/serializers/AtherConfigSessionSerializer\$writeTo\$2;" &&
            method.implementation?.instructions?.any { (it as? com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction)?.reference.toString().contains("json/c;->b(Lkotlinx/serialization/j;Ljava/lang/Object;)Ljava/lang/String;") } == true
    }
)

/** The collector that copies every emitted session into the cache field. */
object CollectorSetSessionFingerprint : Fingerprint(
    custom = { method, _ ->
        method.definingClass == "Lcom/ather/common/datastore/SessionManager\$initDataStore\$1;" &&
            method.implementation?.instructions?.any { (it as? com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction)?.reference.toString().contains("SessionManager;->access\$setUserSession\$p(") } == true
    }
)

/**
 * Wires the override storage into the app:
 *  - readFrom: override bytes win, Tink decrypt otherwise (session + config)
 *  - SessionManager ctor: bootstrap the cache from the override file
 *  - collector: blank-token emissions never clobber the cache
 *  - writeTo: every session/config write mirrors to the plaintext file
 */
@Suppress("unused")
val sessionImportWiringPatch = patch(
    name = "Session import",
    description = "Reads/writes the plaintext session + config files (session import).",
    default = true
) {
    compatibleWith(ATHER_COMPAT)

    dependsOn(sessionStoragePatch)

    execute {
        // ---------------------------------------------------------------
        // 1. UserSession readFrom — call patch_getSessionBytes after the
        //    bytes are read, before the empty check.
        // ---------------------------------------------------------------
        val sessionRead = ReadBytesCallFingerprint.method
            ?: throw PatchException("UserSession readFrom not found")
        val readCallIndex = sessionRead.implementation!!.instructions.indexOfFirst {
            (it as? com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction)?.reference.toString().contains("c0;->b(Ljava/io/InputStream;)[B")
        }
        // move-result-object follows the call.
        val insertIndex = readCallIndex + 2
        sessionRead.addInstructions(
            insertIndex,
            """
                invoke-static { p0 }, Lcom/ather/common/datastore/serializers/UserSessionSerializer;->access${'$'}getCryptoManager${'$'}p(Lcom/ather/common/datastore/serializers/UserSessionSerializer;)Lcom/ather/common/utils/coreUtils/m;
                move-result-object v0
                invoke-static { v2, v0 }, $EDS;->patch_getSessionBytes([BLcom/ather/common/utils/coreUtils/m;)[B
                move-result-object v2
            """
        )

        // ---------------------------------------------------------------
        // 2. AtherConfig readFrom — same wiring (uses v3 as scratch).
        // ---------------------------------------------------------------
        val configRead = ConfigReadBytesCallFingerprint.method
            ?: throw PatchException("AtherConfig readFrom not found")
        val configCallIndex = configRead.implementation!!.instructions.indexOfFirst {
            (it as? com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction)?.reference.toString().contains("c0;->b(Ljava/io/InputStream;)[B")
        }
        configRead.addInstructions(
            configCallIndex + 2,
            """
                invoke-static { p0 }, Lcom/ather/common/datastore/serializers/AtherConfigSessionSerializer;->access${'$'}getCryptoManager${'$'}p(Lcom/ather/common/datastore/serializers/AtherConfigSessionSerializer;)Lcom/ather/common/utils/coreUtils/m;
                move-result-object v3
                invoke-static { v2, v3 }, $EDS;->patch_getConfigBytes([BLcom/ather/common/utils/coreUtils/m;)[B
                move-result-object v2
            """
        )

        // ---------------------------------------------------------------
        // 3. SessionManager ctor — bootstrap the cached session.
        // ---------------------------------------------------------------
        val ctor = SessionCacheFieldFingerprint.method
            ?: throw PatchException("SessionManager ctor not found")
        val iputIndex = ctor.implementation!!.instructions.indexOfFirst {
            it.opcode.name == "IPUT_OBJECT" && (it as? com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction)?.reference.toString().contains("SessionManager;->userSession:")
        }
        ctor.addInstructions(
            iputIndex,
            """
                invoke-static { v3 }, $EDS;->patch_bootstrapSession(Lcom/ather/common/datastore/models/UserSession;)Lcom/ather/common/datastore/models/UserSession;
                move-result-object v3
            """
        )

        // ---------------------------------------------------------------
        // 4. Collector — skip blank-token emissions.
        // ---------------------------------------------------------------
        val collector = CollectorSetSessionFingerprint.method
            ?: throw PatchException("initDataStore collector not found")
        val setUserIdx = collector.implementation!!.instructions.indexOfFirst {
            (it as? com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction)?.reference.toString().contains("SessionManager;->access\$setUserSession\$p(")
        }
        // The userToken length is computed right before; reuse it as the guard.
        collector.addInstructionsWithLabels(
            setUserIdx,
            """
                invoke-virtual { v0 }, Lcom/ather/common/datastore/models/UserSession;->getUserToken()Ljava/lang/String;
                move-result-object p1
                invoke-virtual { p1 }, Ljava/lang/String;->length()I
                move-result p1
                if-nez p1, :do_set
            """,
            ExternalLabel("do_set", setUserIdx)
        )

        // ---------------------------------------------------------------
        // 5. writeTo hooks — mirror writes to the plaintext files.
        // ---------------------------------------------------------------
        val sessionWrite = SessionWriteSerializeFingerprint.method
            ?: throw PatchException("UserSession writeTo not found")
        val swIdx = sessionWrite.implementation!!.instructions.indexOfFirst {
            (it as? com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction)?.reference.toString().contains("json/c;->b(Lkotlinx/serialization/j;Ljava/lang/Object;)Ljava/lang/String;")
        }
        sessionWrite.addInstructions(
            swIdx + 2,
            """
                const-string v3, "session-plain.json"
                invoke-static { v0, v3 }, $EDS;->patch_writeOverrideFile(Ljava/lang/String;Ljava/lang/String;)V
            """
        )

        val configWrite = ConfigWriteSerializeFingerprint.method
            ?: throw PatchException("AtherConfig writeTo not found")
        val cwIdx = configWrite.implementation!!.instructions.indexOfFirst {
            (it as? com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction)?.reference.toString().contains("json/c;->b(Lkotlinx/serialization/j;Ljava/lang/Object;)Ljava/lang/String;")
        }
        configWrite.addInstructions(
            cwIdx + 2,
            """
                const-string v3, "ather-config-plain.json"
                invoke-static { v0, v3 }, $EDS;->patch_writeOverrideFile(Ljava/lang/String;Ljava/lang/String;)V
            """
        )
    }
}
