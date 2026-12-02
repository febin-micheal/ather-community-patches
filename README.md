# Ather Community Patches

Morphe patches for the official **Ather Energy** app (`com.athermobileapp`) that let it run
**without in-app login** on re-signed builds — GrapheneOS, microG, and custom ROMs.

## Why

Ather's fast-charging network requires topping up your wallet **from the official app**.
On GrapheneOS (or any ROM without Play Integrity), the official app's login is impossible:
Firebase App Check and Google's Identity Toolkit reject any build that isn't signed with
Ather's certificate. This patch bundle breaks that wall:

- the app runs past every anti-tamper gate,
- it imports your **real account session** from a plaintext file (produced by a one-time
  scripted login on any donor Android device),
- it signs itself into Firebase with the account's own custom token (exchanged with the
  official cert hash, which is all Google validates),
- it routes as a scooter owner, so dashboards, the scooter switcher, the charge grid,
  trip planning and the wallet all work.

## Patches

| Patch | What it does |
|---|---|
| **Integrity bypass** | Neutralizes all 7 anti-tamper gates (security-mode check, native runtime guard, native signature check, startup integrity, firebase integrity verdicts, SecureConfig flag). |
| **Session storage helpers** | Adds the plaintext override-file storage to `EncryptedDataStoreKt`. |
| **Session import** | Wires the DataStore read/write paths to the override files: reads `session-plain.json` + `ather-config-plain.json`, mirrors every session write back, bootstraps the session cache at construction, and guards blank-session emissions. |
| **Owner routing** | Forces the owner route, signs into Firebase with the account custom token, and sends the official cert hash to Google's Identity Toolkit. |
| **microG compatibility** | Shrinks the AppCheck wait from 10 s to 100 ms (microG can't attest) and fixes the PairIP manifest wrapper. |

## The user workflow (be honest in the README!)

The Morphe patch installs in minutes, but the login wall is **server-enforced**
(Ather's API rejects login requests without a valid Firebase AppCheck token —
error 1013/1014 — and microG cannot mint one). So each user needs their session
imported **once**:

1. **Patch** the 13.6.0 XAPK with Morphe Manager (picks the bundle, patches, done).
2. **Get your session** (one-time, ~5 minutes): on ANY rooted Android that passes
   Play Integrity — your old phone or a friend's — run the official Ather app and
   the helper script (`docs/appcheck-full.js` via frida-server). It performs the
   OTP login (code arrives on YOUR phone) and produces two JSON files.
3. **Transfer** `session-plain.json` + `ather-config-plain.json` to your patched
   phone's `Android/data/com.athermobileapp/files/`.
4. **Open the app** — signed in, both scooters, charge grid, trip planner, wallet.

The imported session keeps working for **months** (the account token is valid
until you log in elsewhere; the app's own write-hooks keep the files current).
Re-import only if you log into the account on another official app install.

A friend with a rooted phone can do step 2 for you in one sitting — the session
is per-account, produced with your own OTP.

## Using this bundle in Morphe Manager

Add the patch source by URL: `febin-micheal/ather-community-patches`
(Manager → patch sources → add GitHub URL). Then pick **Ather**, patch the
13.6.0 XAPK from APKMirror, and install. Releases land as tags on this repo.

## Requirements

- The override files (see `PORTING.md` § "Getting a session"):
  - `Android/data/com.athermobileapp/files/session-plain.json`
  - `Android/data/com.athermobileapp/files/ather-config-plain.json`
  written by a scripted login on any Android device that passes Play Integrity
  (rooted device with a valid keybox, or just a normal phone with the official app).

## Status

Verified live against **Ather 13.6.0 (build 327)** on GrapheneOS (Pixel 6a, microG):
dashboard, live telemetry, scooter switcher (2 scooters), charge grid with live
availability, trip planner, wallet top-up — all working.

Known limitations:
- free-text place autocomplete fails (Mappls API keys are signature-bound);
  map rendering, chargers and saved places still work.
- newer Ather app versions need the fingerprints re-verified (see `PORTING.md`).
