# Build & publish the Ather Community Patches bundle

## 1. One-time: grant your GitHub token the packages scope

Morphe's patcher plugin lives in a GitHub Packages registry; your `gh` token needs
`read:packages`:

```bash
gh auth refresh -s read:packages
# complete the browser prompt, then verify:
gh auth status | grep read:packages
```

## 2. Build the patches bundle

```bash
cd ~/ather-community/morphe-patches-template
./gradlew :patches:build :patches:generatePatchesList
# output: patches/build/libs/patches-0.1.0.mpb (or .jar) + patches-bundle.json
```

## 3. Publish (community distribution)

Morphe community bundles are distributed as a GitHub repo with releases:

```bash
# Create the public repo
gh repo create ather-community-patches --public --source . --push

# Tag a release with the built bundle
gh release create v0.1.0 patches/build/libs/*.mpb patches/build/libs/*.json \
  --title "v0.1.0 — Ather 13.6.0 (327)" \
  --notes "First community release. Verified live on GrapheneOS Pixel 6a (microG):
integrity bypass, session import, owner routing, wallet/charge grid working.
See PORTING.md for the full verified smali record."
```

## 4. Submit to the Morphe community list

Morphe Manager reads community bundle repos. Submit the repo URL through the
Morphe App's contribution channel (their GitHub — MorpheApp — discussion or the
form referenced in their docs). Users then pick "Ather" in Morphe Manager, are
sent to APKMirror for the 13.6.0 XAPK, and patch straight away.

## 5. What users need besides the patch

The patches can't mint the session by themselves — a user needs the override
files written after a scripted login on ANY device that passes Play Integrity
(rooted with keybox, or a normal phone). The helper lives in this repo's docs:
- `docs/appcheck-full.js` — on-device challenge→mint→exchange→OTP-send
- `docs/ather-login.py` — mint/send/verify/push pipeline
Both need the donor device running frida-server. Write a friendly guide for
non-rooted users (a rooted friend does the login, then transfers the two JSON
files) — that's the community workflow.

## 6. Updating to a new Ather app version

1. Decompile the new base: `apktool d base.apk -o proj-new`
2. Diff against `~/ather-community/patch136/proj/` (the verified 13.6.0 tree)
3. Re-check every fingerprint in `patches/src/main/kotlin/app/athercommunity/patches/`
4. Test-launch after build (see docs/LOGIN-WALL.md "BUILD NOTE" about flaky dex
   assembly — rebuild until clean and always smoke-test)
