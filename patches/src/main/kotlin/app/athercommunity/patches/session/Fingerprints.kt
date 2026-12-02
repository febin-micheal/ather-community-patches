package app.athercommunity.patches.session

import app.morphe.patcher.Fingerprint

/**
 * DataStore serializer read coroutine: `UserSessionSerializer$readFrom$2.invokeSuspend`.
 */
object UserSessionReadFingerprint : Fingerprint(
    definingClass = "Lcom/ather/common/datastore/serializers/UserSessionSerializer\$readFrom\$2;"
)

/** Same, for the AtherConfig store. */
object AtherConfigReadFingerprint : Fingerprint(
    definingClass = "Lcom/ather/common/datastore/serializers/AtherConfigSessionSerializer\$readFrom\$2;"
)

/** Session write coroutine: `UserSessionSerializer$writeTo$2.invokeSuspend`. */
object UserSessionWriteFingerprint : Fingerprint(
    definingClass = "Lcom/ather/common/datastore/serializers/UserSessionSerializer\$writeTo\$2;"
)

/** Config write coroutine. */
object AtherConfigWriteFingerprint : Fingerprint(
    definingClass = "Lcom/ather/common/datastore/serializers/AtherConfigSessionSerializer\$writeTo\$2;"
)

/** The shared crypto helper class that holds `decodeStoredCiphertext`. */
object EncryptedDataStoreKtFingerprint : Fingerprint(
    definingClass = "Lcom/ather/common/datastore/serializers/EncryptedDataStoreKt;"
)

/** The SessionManager two-arg constructor (initializes the `userSession` cache). */
object SessionManagerCtorFingerprint : Fingerprint(
    custom = { method, _ ->
        method.definingClass == "Lcom/ather/common/datastore/SessionManager;" &&
            method.name == "<init>" && method.parameterTypes.size == 2
    }
)

/** The collector that copies every emitted session into the cache field. */
object InitDataStoreCollectorFingerprint : Fingerprint(
    definingClass = "Lcom/ather/common/datastore/SessionManager\$initDataStore\$1;"
)
