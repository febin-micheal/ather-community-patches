# Porting record — Ather 13.6.0 verified smali edits

This is the ground truth: every edit below was applied, built, installed and
verified live on a GrapheneOS Pixel 6a (microG) with the official 13.6.0 (327) app.
The Morphe patches in `patches/src/main/kotlin/app/athercommunity/` are ports of
these edits. If a Morphe patch fails on a newer app version, compare against this
file and the decompiled tree at `~/ather-community/patch136/proj/`.

## Files edited (decompiled tree)

1. `smali_classes2/com/ather/common/datastore/serializers/EncryptedDataStoreKt.smali`
   - added: getSessionBytes, getConfigBytes, bootstrapSession, writeOverride,
     writeOverrideConfig, logObj, firebaseSignIn (see the Morphe port for cleaned-up
     versions)
2. `smali_classes2/com/ather/common/datastore/serializers/UserSessionSerializer$readFrom$2.smali`
   - after `move-result-object v2` of the c0.b(InputStream) call:
     crypto fetch + getSessionBytes; empty-check moved after
   - catches (catch_0..3): move-exception + ASO log
3. same for `AtherConfigSessionSerializer$readFrom$2.smali` (getConfigBytes, v3 scratch)
4. `smali_classes2/com/ather/common/datastore/SessionManager.smali`
   - 2-arg <init>: bootstrapSession before `iput-object v3 -> userSession`
5. `smali_classes2/com/ather/common/datastore/SessionManager$initDataStore$1.smali`
   - collector: skip setUserSession when userToken length == 0
6. `smali_classes2/com/ather/common/datastore/models/UserVariantFactory.smali`
   - create(): always Owner (const 0x2 for the null-profile path, direct Owner sget)
7. `smali_classes3/com/athermobileapp/ui/main/w1$a.smali`
   - FirebaseAuth->f null check: when null, invoke firebaseSignIn on the saved
     session (v13 = UserSession saved after the check-cast); .locals 14
   - catch_1 handler: move-exception + ASO log
8. `smali_classes4/com/google/android/gms/internal/firebase-auth-api/zzafx.smali`
   - zza() returns the OFFICIAL cert sha1: "385607F06926CED3C0630914BC6B78AC2BA99211"
9. `smali_classes3/com/athermobileapp/AtherApplication.smali`
   - const-wide/16 v6, 0x2710 -> 0x64 (AppCheck timeout 10s -> 100ms)
10. `smali_classes3/com/ather/coreUtils/i0` (i0.b -> always i0$a$c = Secure)
11. `smali_classes2/com/ather/common/security/NativeRuntimeGuard.a -> const true`
12. SignatureGuard.a -> const true (native signature check; the silent-close culprit)
13. `smali_classes3/com/ather/firebase/integrity/o.d/e -> always Passed`
14. `smali_classes3/com/athermobileapp/startupintegrity/c.a/b -> const true`
15. Manifest: application android:name = com.athermobileapp.AtherApplication
    (removes the PairIP wrapper)

## Config values (Remote Config injection)

From a donor device's Firebase Remote Config cache
(`/data/data/com.athermobileapp/files/frc_*_firebase_activate.json`):
- `scooter_sku_asset_info` -> AtherConfigData.skuColorAndAssetMapping
  (scooter colours/assets; Remote Config fetch fails on microG)
- `ather_config` -> AtherConfigData.atherConfig sub-fields

## Session JSON

Built from the app's own empty-session serialization (2557 bytes at 13.6.0),
with these fields filled: userId, userToken, uuid (from the JWT user_uuid claim),
firebaseToken, userDbUrl, firstName/lastName/displayName, contactNo, email,
isContactVerified, selectedScooterId/Uuid/Identifier.
Do NOT hand-write the JSON: the kotlinx strict decode rejects missing required
fields. Copy the template, replace values.

## The scripted login (donor device)

`~/ather-community/capture/appcheck-full.js` (Frida on the donor):
challenge -> Play Integrity JWS (nonce = RAW challenge) -> AppCheck exchange ->
OTP send (9a11, country_code "IN") -> 9a12 verify -> token.
Needs: device passes Play Integrity (keybox valid), official app installed from Play.
