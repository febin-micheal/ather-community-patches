package app.athercommunity.patches.session

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.addMethod
import app.athercommunity.patches.shared.Constants.ATHER_COMPAT
import com.android.tools.smali.dexlib2.AccessFlags

private const val EDS = "Lcom/ather/common/datastore/serializers/EncryptedDataStoreKt;"
private const val OFFICIAL_CERT_SHA1 = "385607F06926CED3C0630914BC6B78AC2BA99211"

/**
 * Makes the app route as an owner and establishes a Firebase Auth session with the
 * account's custom token (exchanged with the official cert hash, which is all
 * Google's Identity Toolkit actually validates).
 */
@Suppress("unused")
val ownerRoutingPatch = patch(
    name = "Owner routing",
    description = "Routes as a scooter owner and signs the app into Firebase with the account's custom token.",
    default = true
) {
    compatibleWith(ATHER_COMPAT)

    dependsOn(sessionStoragePatch)

    execute {
        // ---------------------------------------------------------------
        // 1. UserVariantFactory.create -> always UserRole$Ather$Owner.
        //    (isLoggedIn is computed from the scooter list, which is empty
        //     on a fresh import; forcing Owner routes to the Home screen.)
        // ---------------------------------------------------------------
        val create = UserVariantFactoryCreateFingerprint.method
            ?: throw PatchException("UserVariantFactory.create not found")
        create.addInstructions(
            0,
            """
                sget-object p0, Lcom/ather/common/datastore/models/UserRole${'$'}Ather${'$'}Owner;->INSTANCE:Lcom/ather/common/datastore/models/UserRole${'$'}Ather${'$'}Owner;
                goto :mapped
                :mapped
                nop
            """
        )
        // The switch below maps the profile ordinal; force p0 = 2 (Owner) instead.
        create.addInstructions(
            0,
            """
                const/4 p0, 0x2
            """
        )

        // ---------------------------------------------------------------
        // 2. Firebase custom-token sign-in helper on EncryptedDataStoreKt.
        // ---------------------------------------------------------------
        val eds = EncryptedDataStoreKtFingerprint.classDef
            ?: throw PatchException("EncryptedDataStoreKt not found")
        eds.addMethod(
            name = "patch_firebaseSignIn",
            accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
            returnType = "Z",
            parameters = listOf("Lcom/ather/common/datastore/models/UserSession;"),
            smali = """
                :try_start
                invoke-virtual { p0 }, Lcom/ather/common/datastore/models/UserSession;->getFirebaseToken()Ljava/lang/String;
                move-result-object v5
                invoke-static { v5 }, Lkotlin/text/c0;->J(Ljava/lang/CharSequence;)Z
                move-result v1
                if-eqz v1, :sign_in
                const/4 v0, 0x0
                return v0
                :sign_in
                invoke-static {}, Lcom/google/firebase/auth/FirebaseAuth;->getInstance()Lcom/google/firebase/auth/FirebaseAuth;
                move-result-object v0
                iget-object v1, v0, Lcom/google/firebase/auth/FirebaseAuth;->e:Lcom/google/android/gms/internal/firebase-auth-api/zzacq;
                iget-object v2, v0, Lcom/google/firebase/auth/FirebaseAuth;->a:Lcom/google/firebase/e;
                iget-object v3, v0, Lcom/google/firebase/auth/FirebaseAuth;->i:Ljava/lang/String;
                new-instance v4, Lcom/google/firebase/auth/FirebaseAuth${'$'}c;
                invoke-direct { v4, v0 }, Lcom/google/firebase/auth/FirebaseAuth${'$'}c;-><init>(Lcom/google/firebase/auth/FirebaseAuth;)V
                invoke-virtual { v1, v2, v5, v3, v4 }, Lcom/google/android/gms/internal/firebase-auth-api/zzacq;->zza(Lcom/google/firebase/e;Ljava/lang/String;Ljava/lang/String;Lcom/google/firebase/auth/internal/n0;)Lcom/google/android/gms/tasks/Task;
                const/4 v0, 0x1
                return v0
                :try_end
                .catch Ljava/lang/Throwable; { :try_start .. :try_end } :catch
                :catch
                move-exception v0
                const/4 v0, 0x0
                return v0
            """
        )

        // ---------------------------------------------------------------
        // 3. initializeApp: when FirebaseAuth.currentUser is null, fire the
        //    sign-in (fire and forget; the token persists for later runs).
        //    The session object is saved into a fresh register right after
        //    the UserSession cast.
        // ---------------------------------------------------------------
        val initApp = InitializeAppCoroFingerprint.method
            ?: throw PatchException("initializeApp coroutine not found")

        // Find the FirebaseAuth;->f field read.
        val fbCheckIdx = initApp.implementation!!.instructions.indexOfFirst {
            (it as com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction).reference.toString().contains("FirebaseAuth;->f:Lcom/google/firebase/auth/FirebaseUser;")
        }
        if (fbCheckIdx < 0) throw PatchException("FirebaseAuth currentUser check not found")

        // The session save: after `check-cast p1, UserSession` (right after :goto_0).
        val castIdx = initApp.implementation!!.instructions.indexOfFirst {
            it.opcode.name == "CHECK_CAST" && (it as com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction).reference.toString().contains("datastore/models/UserSession;")
        }
        if (castIdx < 0) throw PatchException("UserSession cast not found")
        initApp.addInstructions(
            castIdx + 1,
            "move-object/from16 v13, p1"
        )
        // .locals must accommodate v13: addFreeRegisters is not needed because the
        // method already has 14 locals in 13.6.0 (verified); if not, this throws and
        // the port must be revisited for that app version.
        val locals = initApp.implementation!!.registerCount
        if (locals < 14) throw PatchException(
            "initializeApp has only $locals registers; the v13 session save needs 14 — port the register fix from PORTING.md"
        )

        // Insert the sign-in call where the null-user branch would go to the
        // logged-out path. The verified edit replaces `goto/16 :goto_5` (the
        // not-logged-in jump) with the sign-in call falling through.
        initApp.addInstructions(
            fbCheckIdx + 4,
            """
                invoke-static { v13 }, $EDS;->patch_firebaseSignIn(Lcom/ather/common/datastore/models/UserSession;)Z
                move-result v8
            """
        )

        // ---------------------------------------------------------------
        // 4. Identity Toolkit: send the OFFICIAL cert hash. Google's
        //    Identity Toolkit blocks re-signed clients; it only validates
        //    that the X-Android-Cert hash matches the API key's app.
        // ---------------------------------------------------------------
        val certProvider = CertHashProviderFingerprint.method
            ?: throw PatchException("zzafx.zza not found")
        certProvider.addInstructions(
            0,
            """
                const-string p0, "$OFFICIAL_CERT_SHA1"
                return-object p0
            """
        )
    }
}
