# The complete Ather login wall (verified 2026-11-30)

Everything below was verified live on devices, not read off forums.

## The wall, layer by layer

1. **Athr+ (`io.ather.pro`) can never do OTP login.** Ather's login routes
   (`cerberus.ather.io/api/v2/req/9a11` send-OTP, `/api/v2/req/9a12` verify)
   require a Firebase App Check token minted by the official app: bound to the
   official signing certificate + Ather's Firebase project. Error 1013 (no
   token) / 1014 (invalid token). The old routes answer "Outdated App version."
   to every client.
2. **Official 13.0.0 (build 313)** — the only 13.x that runs on Android 12 —
   uses the OLD routes. Server always answers "Outdated App version."
   (verified on the rooted POCO, past all local checks).
3. **Official 13.5.0/13.5.1/13.6.0** use the new routes but require
   **Android 12L (SDK 32)+**. The POCO M2 Pro tops out at Android 12 (SDK 31).
4. **The device checks** (13.0.0 `SecurityCheck`, unobfuscated):
   - root packages (`com.topjohnwu.magisk` etc. — data dirs), su binaries at
     every PATH dir, PATH entries containing `/su`, props
     (`ro.debuggable/ro.secure/ro.build.tags`), rw `/system` mounts,
     permissive SELinux,
   - frida: `/proc/*/cmdline` contains "frida", `/proc/net/tcp` ports 27050
     (0x69aa) / 27051 (0x69ab), files `/data/local/tmp/frida-server` etc.
   - Defeated on the POCO by: uninstalling the Magisk manager app (kept
     magiskd) + `magisk --denylist` for the package (hides `/product/bin/su`
     mounted by a module) + renaming frida-server to `/data/adb/.cache/fdaemon`
     on port 38042.
5. **The forced Play update flow** is driven by Remote Config
   `app_force_update` (true = immediate/un-dismissable, false = flexible/
   dismissable). The cached config lives at
   `/data/data/com.athermobileapp/files/frc_<project>_firebase_activate.json`
   and can be edited with root; the app re-fetches and overwrites it, so the
   edit must be protected by firewalling the app's UID during startup:
   `iptables -I OUTPUT -m owner --uid-owner 10254 -j REJECT` → launch → wait
   ~25 s → remove rule.
6. **The session store** (`files/datastore/user-session.json`) is encrypted
   with an Android Keystore key (AES/GCM) — not extractable off-device.
   `allowBackup=false`. Token extraction requires Frida injection (root).
7. **Firebase App Check exchange** (verified against the real API):
   - `POST firebaseappcheck.googleapis.com/v1/projects/435146131305/apps/
     1:435146131305:android:4a05ee58548d3740:generatePlayIntegrityChallenge?key=<key>`
     → one-time `challenge` (TTL 300 s)
   - challenge becomes the **nonce** of the Play Integrity token request
     (random nonce ⇒ "App attestation failed" at exchange)
   - `POST ...:exchangePlayIntegrityToken` with `{"playIntegrityToken": jws}`
     and headers `X-Android-Package: com.athermobileapp`,
     `X-Android-Cert: <sha1 hex>` (hex passes the key restriction; base64
     breaks it), `X-Firebase-Client: android-…`.
   - Ather's key: `<ATHER_API_KEY — extract from the official app with apktool, see LOGIN-WALL.md>`.
   - **The exchange rejects the token with "App attestation failed" unless the
     Play Integrity verdict includes MEETS_DEVICE_INTEGRITY.**
8. **Play Integrity device verdict requires an unmodified device.** Any
   Magisk-rooted phone has an unlocked bootloader ⇒ verdict fails. PIF +
   TrickyStore can pass it only with a **valid (non-expired, non-revoked)
   keybox** — the POCO's TrickyStore keybox expired 2026-01-12 and its
   `tee_status` is `teeBroken=true`. This is exactly the "keybox.xml method"
   (microG issue #3190): real, but an arms race against Google's revocations.
9. **App recognition**: the app must also be installed **from Play** for the
   verdict to be PLAY_RECOGNIZED (sideloaded installs are rejected). With a
   passing device verdict, Play lists the app normally.

## Net result

OTP login is possible only on: Android 12L+, app installed from Play, device
verdict passing (stock device, or Magisk + valid keybox via TrickyStore).
Token extraction additionally needs root on that device — so the pipeline
device must be: **12L+ ROM + Magisk/KernelSU + TrickyStore with a valid
keybox + Play Store install of 13.6.0**, then:

```
login in the official app → frida attach (hook-capture-only.js) → capture
Authorization header → ather_session.json → adb push to the Pixel →
Athr+ auto-imports at startup
```

## Artifacts in this folder

- `hook-capture-only.js` — steady-state token capture (only hook needed at
  login-complete stage)
- `get-integrity-token.js` — mints a Play Integrity JWS bound to Ather's
  project (works; token reads via the concrete classes `…integrity.c` (request
  builder) and `…integrity.ah` (response))
- `trace-checks.js` — calls each SecurityCheck method and reports which fires
- `hook-ather4.js`, `hook-ather5.js` — full gate bypasses for 13.0.0 (spawn
  mode); work, but the MIUI ANR watchdog kills Frida-gated startups on the
  POCO — prefer the no-Frida path (DenyList + frc edit + iptables dance)
- `capture.sh` — donor/parse/import orchestrator (numbers pre-filled)

## Devices status (2026-11-30)

| Device | verdict | 12L+ | result |
| --- | --- | --- | --- |
| the Pixel 6a (test device) (GrapheneOS) | device fails (never passes) | yes | official app blocks at its own screen |
| Rooted POCO M2 Pro (Android 12, Magisk, expired keybox) | device fails | no | 13.0.0 runs but old routes; 13.5+ won't install |
| Any stock 12L+ phone | passes | yes | login works, but no root ⇒ no extraction |
| POCO with crDroid (13/14) + fresh keybox | passes | yes | **full pipeline viable** |

---

## THE WORKING PIPELINE (verified end-to-end 2026-12-01 06:52 IST)

**Result: Athr+ signed in on the GrapheneOS Pixel with live telemetry.**

1. **Donor device**: a rooted POCO M2 Pro (Android 12, Magisk+TrickyStore, keybox
   valid until ~Dec 4 2026), official 13.6.0 app **installed from Play**
   (side-load alone fails the AppCheck exchange — Play-recognition matters).
2. **Device verdict**: SPIC all-green (basic+device+strong). TrickyStore
   targets include com.athermobileapp. Dev options were turned OFF for the
   app's own nag; re-enabled for adb afterwards.
3. **AppCheck mint (appcheck-full.js, all three steps on-device via Frida)**:
   - generatePlayIntegrityChallenge (key-restricted REST, X-Android-Cert hex)
   - integrity token with **nonce = RAW challenge string** (NOT b64url —
     double-encoding was the blocker for hours)
   - exchangePlayIntegrityToken → 200 → AppCheck JWT
4. **OTP login (scripted)**: 9a11 (country_code "IN") → SMS on the Pixel →
   read via content://sms → 9a12 → session token.
5. **Import**: ather_session.json (token + vehicle_uuid REQUIRED — the
   validity check rejects token-only files) → adb push to the Pixel →
   Athr+ imports at startup → live.

## Scripts

- `appcheck-full.js` — on-device challenge+mint+exchange+OTP-send (final)
- `ather-login.py` — reusable pipeline (mint/send/verify/push); mint uses
  MINT_JS_SRC inline (13.6.0 classes: integrity.am builder, .aq response)
- `spawn-136.js`, `capture-decrypt.js` — 13.6.0 gate bypasses (PIxel side)
- `decrypt-now.js` — in-process session decrypt (Pixel, for diagnostics)

## Patched official app (com.athermobileapp, re-signed)

Installed on the Pixel as `signed-patched-base8.apk` + splits
(keystore: ather-patch.jks, pass atherpatch). Patches vs official 13.6.0:
1. i0.b(Z) → always Secure
2. NativeRuntimeGuard.a() → true ("no tampering")
3. SignatureGuard.a(x) → true (native signature check was the silent
   finishAndRemoveTask culprit)
4. firebase.integrity.o.d/e → always Passed (startup + periodic verdicts)
5. startupintegrity.c.a/b → Passed; w1.i() no-op; MainActivity$v no-op
6. Manifest application → real AtherApplication (PairIP license check gone)
7. decodeStoredCiphertext reads /sdcard/…/files/session-plain.json override
8. <profileable> for shell profiling

Status on Pixel: installs and launches past all gates; official login is
not usable (AppCheck rejects re-signed builds) — use Athr+ for the session,
or the session-import override for a token file.

## Keybox expiry

TrickyStore keybox expires ~Dec 4 2026 → mint step dies after that until a
fresh keybox is installed. Everything else (Pixel side) is unaffected.

---

## PATCHED OFFICIAL APP — full working recipe (13.6.0, GrapheneOS Pixel)

The app now loads the real account session WITHOUT login. The gates, in order:

1. **Integrity/tamper gates** (i0.b, NativeRuntimeGuard, SignatureGuard native check,
   firebase.integrity.o.d/e, startupintegrity.c.a/b, w1.i, MainActivity$v,
   PairIP Application in manifest) — patched to pass. SignatureGuard.so was the
   silent-close culprit.
2. **DataStore override** (`EncryptedDataStoreKt.getSessionBytes/getConfigBytes`):
   - reads override files via `Context.getExternalFilesDir()` — the literal
     /sdcard/... path is NOT visible to the app's FUSE view on GrapheneOS;
   - `session-plain.json` → UserSession (skips Tink decrypt `m.c`);
   - `ather-config-plain.json` → AtherConfigData (showOnboarding=false,
     isFirstInstall=false);
   - override checked BEFORE the empty-store branch (fresh installs have no
     datastore file yet, readFrom would otherwise never reach the override).
3. **Bootstrap**: `EncryptedDataStoreKt.bootstrapSession()` called in
   `SessionManager.<init>` — parses session-plain.json into the cached
   `userSession` field so sync readers (nav, w1.n()) see the token from t=0,
   before the DataStore coroutine emits.
4. **MainViewModel.initializeApp (w1$a)** — the FINAL gate: requires
   `FirebaseAuth.currentUser != null` (impossible on re-signed build / microG).
   Patched to constant true. Requires userToken + firebaseToken non-blank.
5. **Session JSON**: must be the app's own serialization format. Capture the
   empty-session template from the app's own decrypt (frida hook m.c on a
   donor) and fill in userId/userToken/uuid/firebaseToken/userDbUrl/name/
   contactNo/email/selectedScooter*. Do NOT hand-roll: kotlinx strict decode
   rejects explicit nulls for non-nullable fields (refreshToken:null in the
   template is FINE — it matches the model default).

### Verified decisions traced in smali
- w1.n() = SessionManager.getUserSession().userToken.isNotBlank()
- e4.b(): n()==false → Screen$OnboardingScreen; contact checks → Auth$AddOrUpdate
- MainViewModel.initializeApp (w1$a): first(sessionStore) → checks
  userToken, firebaseToken, FirebaseAuth.currentUser → startup use case

### Build tree
- ~/ather-community/patch136/proj — decompiled patched base (persistent!)
- ~/ather-community/patch136/build.sh — build+sign+install+push+launch
- ~/ather-community/tools/apktool.jar (2.11.1)
- ~/ather-community/patch136/ather-patch.jks (pass atherpatch/atherpatch)
- Keystore changed on 2026-12-01 after /tmp wipe → cert differs from earlier
  installs → uninstall+reinstall required (override JSONs preserved on laptop)

---

## FINAL STATE (2026-12-02, app WORKING on Pixel)

The official 13.6.0 app on GrapheneOS Pixel now:
- boots past all integrity gates, loads the real session (bootstrap),
- routes to OWNER Home (UserVariantFactory forced Ather$Owner),
- shows LIVE scooter telemetry (42%, 31km Warp, tyre-pressure alerts),
- Firebase Auth signs in via signInWithCustomToken (identitytoolkit REST
  accepts the OFFICIAL cert hash in X-Android-Cert — zzafx.zza() returns
  385607F06926CED3C0630914BC6B78AC2BA99211; App Check NOT needed for
  identitytoolkit),
- Ktor AppCheck interceptor timeout 10s → 100ms (microG can't mint AppCheck),
- Ktor logging level NONE → ALL with logcat tag "KTOR" (full HTTP visibility
  — used to debug, keep it for diagnostics),
- blank-token DataStore emissions skipped, session override file wins.

Remaining known gaps (session-data related, not gate related):
- scooter switcher: session JSON has scooters:[] — both real scooters
  (s_45009 on gamma shard, s_65034 on delta shard) known from
  /api/v2/auth/user/scooters/firebase-dbs (Bearer works);
  next step: populate scooters[]/scooterProfiles/selectedScooter from
  real data or capture the app's own session write.
- a few account sections may need the same treatment.

Build: ~/ather-community/patch136/build.sh (persistent).

## Session state after the colour/session round (2026-12-02 01:55)

WORKING on the Pixel:
- app boots, owner dashboard, live telemetry/TPMS, both scooters + switcher,
  grid charger list w/ tariffs, trip planner (Home/Work/Saved route calc +
  "Send to scooter"), Google map RENDERING, account/subscriptions (2/2 active)
- session + config self-maintain via write hooks (UserSessionSerializer and
  AtherConfigSessionSerializer writeTo -> plaintext mirror to override files)
- skuColorAndAssetMapping injected from POCO's Firebase Remote Config cache
  (frc_*_firebase_activate.json, key scooter_sku_asset_info) -> real scooter
  colours load from ather-assets.ather.io

REMAINING ISSUES:
1. Place autocomplete search: Mappls SDK returns "Place not found 9011".
   - Mappls credentials decrypt EMPTY even on the POCO (real app): the
     setters are never called, no HTTP request fires. Suspect Mappls keys
     are signature-bound to the official app (MapmyIndia validates caller
     app signature) OR the SecureConfig native decrypt needs something we
     haven't identified. Key names probed: MMI_REST_API_KEY etc -> empty.
   - Trip planning still usable via saved places + Locate on map.
2. Settings gear on scooter card: still absent (gates unknown).
3. Ktor logging tag "KTOR" + Mappls logging tag "MAPPLS" are diagnostic.

BUILD NOTE: apktool full rebuilds are FLAKY — org/maplibre egl b$b->values()
 intermittently fails with "Error while writing instruction at code offset
 0x2" (smali writer bug); a "successful" build after a failure may reuse
 corrupted dex artifacts (symptom: NoClassDefFoundError kotlinx/coroutines/m2
 at app start). FIX: rm -rf proj/build, rebuild, and if maplibre error
 recurs, simplify b$b.smali values() (remove clone/check-cast). Always
 verify with a launch before shipping.
