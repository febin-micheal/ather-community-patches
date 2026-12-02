package app.athercommunity.patches.session

import app.morphe.patcher.Fingerprint

/** `UserVariantFactory.create(Z, UserProfiles, ScooterState)` — the role decision. */
object UserVariantFactoryCreateFingerprint : Fingerprint(
    definingClass = "Lcom/ather/common/datastore/models/UserVariantFactory;",
    name = "create"
)

/** MainViewModel.initializeApp coroutine (`w1$a.invokeSuspend`). */
object InitializeAppCoroFingerprint : Fingerprint(
    definingClass = "Lcom/athermobileapp/ui/main/w1\$a;",
    name = "invokeSuspend"
)

/** The Identity Toolkit cert-hash provider (`zzafx.zza()` returns the app SHA-1 hex). */
object CertHashProviderFingerprint : Fingerprint(
    definingClass = "Lcom/google/android/gms/internal/firebase-auth-api/zzafx;",
    name = "zza",
    returnType = "Ljava/lang/String;"
)
