package app.athercommunity.patches.session

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.addMethod
import app.athercommunity.patches.shared.Constants.ATHER_COMPAT
import com.android.tools.smali.dexlib2.AccessFlags

/**
 * Adds the plaintext-override helpers to `EncryptedDataStoreKt` and mirrors every
 * session/config write back to the external files directory.
 *
 * The injected smali is a faithful port of the edits verified live on
 * Ather 13.6.0 (build 327) — see ~/ather-community/patch136/proj/ for the
 * decompiled reference and the repo's PORTING.md for the full edit record.
 *
 * Status: scaffolding — the helper methods below are the verified smali; the
 * call-site wiring (readFrom/writeTo/ctor/collector) is wired in
 * [sessionImportWiringPatch].
 */
@Suppress("unused")
val sessionStoragePatch = patch(
    name = "Session storage helpers",
    description = "Adds the plaintext override-file storage the session import reads and writes.",
    default = false
) {
    compatibleWith(ATHER_COMPAT)

    execute {
        val eds = EncryptedDataStoreKtFingerprint.classDef
            ?: throw PatchException("EncryptedDataStoreKt not found")

        // Helper 1: read a file from the app's external files dir, or null.
        // Used with file names "session-plain.json" and "ather-config-plain.json".
        eds.addMethod(
            name = "patch_getOverrideBytes",
            accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
            returnType = "[B",
            parameters = listOf("Ljava/lang/String;"),
            smali = """
                :try_start
                invoke-static {}, Landroid/app/ActivityThread;->currentApplication()Landroid/app/Application;
                move-result-object v0
                if-eqz v0, :no_file
                const/4 v1, 0x0
                invoke-virtual { v0, v1 }, Landroid/content/Context;->getExternalFilesDir(Ljava/lang/String;)Ljava/io/File;
                move-result-object v0
                if-eqz v0, :no_file
                new-instance v1, Ljava/io/File;
                invoke-direct { v1, v0, p0 }, Ljava/io/File;-><init>(Ljava/io/File;Ljava/lang/String;)V
                invoke-virtual { v1 }, Ljava/io/File;->isFile()Z
                move-result v2
                if-eqz v2, :no_file
                new-instance v2, Ljava/io/FileInputStream;
                invoke-direct { v2, v1 }, Ljava/io/FileInputStream;-><init>(Ljava/io/File;)V
                new-instance v1, Ljava/io/ByteArrayOutputStream;
                invoke-direct { v1 }, Ljava/io/ByteArrayOutputStream;-><init>()V
                const/16 v3, 0x1000
                new-array v3, v3, [B
                :read
                invoke-virtual { v2, v3 }, Ljava/io/FileInputStream;->read([B)I
                move-result v4
                if-lez v4, :done
                const/4 v5, 0x0
                invoke-virtual { v1, v3, v5, v4 }, Ljava/io/ByteArrayOutputStream;->write([BII)V
                goto :read
                :done
                invoke-virtual { v2 }, Ljava/io/FileInputStream;->close()V
                invoke-virtual { v1 }, Ljava/io/ByteArrayOutputStream;->toByteArray()[B
                move-result-object v0
                return-object v0
                :no_file
                const/4 v0, 0x0
                return-object v0
                :try_end
                .catch Ljava/lang/Throwable; { :try_start .. :try_end } :catch
                :catch
                move-exception v0
                const/4 v0, 0x0
                return-object v0
            """
        )

        // Helper 2: write a plaintext file into the app's external files dir.
        // Skips blank sessions (guarded at the call site for the session case).
        eds.addMethod(
            name = "patch_writeOverrideFile",
            accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
            returnType = "V",
            parameters = listOf("Ljava/lang/String;", "Ljava/lang/String;"),
            smali = """
                :try_start
                invoke-static {}, Landroid/app/ActivityThread;->currentApplication()Landroid/app/Application;
                move-result-object v0
                if-eqz v0, :ret
                const/4 v1, 0x0
                invoke-virtual { v0, v1 }, Landroid/content/Context;->getExternalFilesDir(Ljava/lang/String;)Ljava/io/File;
                move-result-object v0
                if-eqz v0, :ret
                new-instance v1, Ljava/io/File;
                invoke-direct { v1, v0, p1 }, Ljava/io/File;-><init>(Ljava/io/File;Ljava/lang/String;)V
                new-instance v0, Ljava/io/FileWriter;
                invoke-direct { v0, v1 }, Ljava/io/FileWriter;-><init>(Ljava/io/File;)V
                invoke-virtual { v0, p0 }, Ljava/io/FileWriter;->write(Ljava/lang/String;)V
                invoke-virtual { v0 }, Ljava/io/FileWriter;->close()V
                :ret
                return-void
                :try_end
                .catch Ljava/lang/Throwable; { :try_start .. :try_end } :catch
                :catch
                move-exception v0
                return-void
            """
        )

        // Helper 3: bootstrap the cached userSession from the override file,
        // used in the SessionManager constructor so sync readers never see an
        // empty session before the DataStore emits.
        eds.addMethod(
            name = "patch_bootstrapSession",
            accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
            returnType = "Lcom/ather/common/datastore/models/UserSession;",
            parameters = listOf("Lcom/ather/common/datastore/models/UserSession;"),
            smali = """
                :try_start
                const-string v0, "session-plain.json"
                invoke-static { v0 }, Lcom/ather/common/datastore/serializers/EncryptedDataStoreKt;->patch_getOverrideBytes(Ljava/lang/String;)[B
                move-result-object v0
                if-eqz v0, :ret
                invoke-static { v0 }, Lkotlin/text/z;->m([B)Ljava/lang/String;
                move-result-object v0
                invoke-static {}, Lcom/ather/common/utils/constants/m;->a()Lkotlinx/serialization/json/c;
                move-result-object v1
                sget-object v2, Lcom/ather/common/datastore/models/UserSession;->Companion:Lcom/ather/common/datastore/models/UserSession${'$'}Companion;
                invoke-virtual { v2 }, Lcom/ather/common/datastore/models/UserSession${'$'}Companion;->serializer()Lkotlinx/serialization/KSerializer;
                move-result-object v2
                check-cast v2, Lkotlinx/serialization/c;
                invoke-virtual { v1, v0, v2 }, Lkotlinx/serialization/json/c;->c(Ljava/lang/String;Lkotlinx/serialization/c;)Ljava/lang/Object;
                move-result-object v0
                check-cast v0, Lcom/ather/common/datastore/models/UserSession;
                return-object v0
                :ret
                return-object p0
                :try_end
                .catch Ljava/lang/Throwable; { :try_start .. :try_end } :catch
                :catch
                move-exception v0
                return-object p0
            """
        )

        // Helper 4: session bytes — override file wins, else the normal
        // decodeStoredCiphertext + Tink decrypt path.
        eds.addMethod(
            name = "patch_getSessionBytes",
            accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
            returnType = "[B",
            parameters = listOf("[B", "Lcom/ather/common/utils/coreUtils/m;"),
            smali = """
                const-string v0, "session-plain.json"
                invoke-static { v0 }, Lcom/ather/common/datastore/serializers/EncryptedDataStoreKt;->patch_getOverrideBytes(Ljava/lang/String;)[B
                move-result-object v0
                if-eqz v0, :normal
                return-object v0
                :normal
                invoke-static { p0 }, Lcom/ather/common/datastore/serializers/EncryptedDataStoreKt;->decodeStoredCiphertext([B)[B
                move-result-object p0
                invoke-virtual { p1, p0 }, Lcom/ather/common/utils/coreUtils/m;->c([B)[B
                move-result-object p0
                return-object p0
            """
        )

        // Helper 5: config bytes — same pattern for the config store.
        eds.addMethod(
            name = "patch_getConfigBytes",
            accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
            returnType = "[B",
            parameters = listOf("[B", "Lcom/ather/common/utils/coreUtils/m;"),
            smali = """
                const-string v0, "ather-config-plain.json"
                invoke-static { v0 }, Lcom/ather/common/datastore/serializers/EncryptedDataStoreKt;->patch_getOverrideBytes(Ljava/lang/String;)[B
                move-result-object v0
                if-eqz v0, :normal
                return-object v0
                :normal
                invoke-static { p0 }, Lcom/ather/common/datastore/serializers/EncryptedDataStoreKt;->decodeStoredCiphertext([B)[B
                move-result-object p0
                invoke-virtual { p1, p0 }, Lcom/ather/common/utils/coreUtils/m;->c([B)[B
                move-result-object p0
                return-object p0
            """
        )
    }
}
