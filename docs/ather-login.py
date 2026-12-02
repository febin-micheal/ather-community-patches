#!/usr/bin/env python3
"""
ather-login.py — full scripted OTP login for the Ather account, producing
an ather_session.json that Athr+ imports automatically.

Chain (all verified working 2026-12-01):
  1. generatePlayIntegrityChallenge  (Firebase App Check, needs Ather's key)
  2. Play Integrity token mint       (Frida inside the official app on the
      donor device — requires the device verdict to pass, i.e. TrickyStore
      with a valid keybox, or a stock certified phone)
  3. exchangePlayIntegrityToken      -> X-Firebase-AppCheck token
  4. POST cerberus.ather.io/api/v2/req/9a11  -> OTP SMS
  5. POST cerberus.ather.io/api/v2/req/9a12  -> session token
  6. build ather_session.json        -> push to the Pixel -> Athr+ imports

Usage:
  python3 ather-login.py mint        # steps 1-3, writes appcheck-token.txt
  python3 ather-login.py send        # step 4, sends the OTP SMS
  python3 ather-login.py verify <otp># step 5+6, writes ather_session.json
  python3 ather-login.py push        # adb push to the Pixel and restart Athr+

Prerequisites: frida-server listening on the donor phone at <DONOR_IP>:38042
(frida -H that address), the official Ather app installed there, and the
device verdict passing. Edit DONOR_IP / PHONE below if they change.
"""

import json, sys, re, subprocess, urllib.request, urllib.error, base64

MINT_JS_SRC = '''
'use strict';
Java.perform(function () {
  setTimeout(function () {
    Java.scheduleOnMainThread(function () {
      try {
        var ActivityThread = Java.use('android.app.ActivityThread');
        var ctx = ActivityThread.currentApplication().getApplicationContext();
        var Factory = Java.use('com.google.android.play.core.integrity.IntegrityManagerFactory');
        var manager = Factory.create(ctx);
        var Builder = Java.use('com.google.android.play.core.integrity.am');
        var request = Builder.$new().setNonce('QVJqaWhzNEZHN0ZZVkdmdlNwQlBCX3JVMmIyR19sWGZCY25pUGpGMl9TM0hXWkVhUDBwX3M0amRVbHpHOVl1anhDM1IwVEVrbnAwTGJ5YWpUUjdDaE5VdGdwcnJpcnVUSTJVcXBtTEFBVkdLRkNJSzZqZzRKT29LQWlEMEh1aFp3ZWhnbVJoOVRVa3pld1lpemxkNXREWG5ud3RvVExFVmFfaVFNY1U9').setCloudProjectNumber(435146131305).build();
        var task = manager.requestIntegrityToken(request);
        var OnSuccess = Java.use('com.google.android.gms.tasks.OnSuccessListener');
        var OnFailure = Java.use('com.google.android.gms.tasks.OnFailureListener');
        var Resp = Java.use('com.google.android.play.core.integrity.aq');
        var successCls = Java.registerClass({
          name: 'com.ather.al.MintSuccessListener',
          implements: [OnSuccess],
          methods: { onSuccess: function (response) {
            var token = String(Java.cast(response, Resp).token());
            console.log('=== INTEGRITY_TOKEN_START ===');
            console.log(token);
            console.log('=== INTEGRITY_TOKEN_END ===');
          }},
        });
        var failureCls = Java.registerClass({
          name: 'com.ather.al.MintFailureListener',
          implements: [OnFailure],
          methods: { onFailure: function (e) { console.log('[-] mint failed: ' + e); }},
        });
        task.addOnSuccessListener(successCls.$new());
        task.addOnFailureListener(failureCls.$new());
      } catch (e) { console.log('[-] ' + e); }
    });
  }, 1500);
});
'''

DONOR_IP = "<DONOR_IP>:38042"
PHONE = "9000000000"  # set to your account number (10 digits, no +91)
COUNTRY = "IN"
DISPLAY_NAME = "You"
PIXEL_SERIAL = None  # auto-pick the non-donor adb device

PROJECT = "435146131305"
APP_ID = "1:435146131305:android:4a05ee58548d3740"
API_KEY = "<ATHER_API_KEY — extract from the official app with apktool, see LOGIN-WALL.md>"
CERT_HEX = "385607F06926CED3C0630914BC6B78AC2BA99211"
PACKAGE = "com.athermobileapp"
TOKEN_FILE = "appcheck-token.txt"
SESSION_OUT = "ather_session.json"
MINT_JS = "<path-to>/get-integrity-token.js"   # builder class: integrity.am (13.6.0) / integrity.c (13.0.0)

LOGIN_HEADERS = {
    "Content-Type": "application/json; charset=UTF-8",
    "Accept": "application/json",
    "Source": "ATHER_APP/13.5.1",
    "X-Platform": "Android",
    "X-Platform-Version": "14",
    "X-Device-Info": "POCO M2 Pro",
    "User-Agent": "Ather/13.5.1 android/12 (POCO M2 Pro)",
}

def http(url, body=None, headers=None):
    req = urllib.request.Request(url, data=body, headers=headers or {})
    try:
        resp = urllib.request.urlopen(req, timeout=30)
        return resp.status, resp.read().decode()
    except urllib.error.HTTPError as e:
        return e.code, e.read().decode()

def mint():
    # 1. challenge
    url = (f"https://firebaseappcheck.googleapis.com/v1/projects/{PROJECT}/"
           f"apps/{APP_ID}:generatePlayIntegrityChallenge?key={API_KEY}")
    code, body = http(url, json.dumps({}).encode(), {
        "Content-Type": "application/json",
        "X-Android-Package": PACKAGE,
        "X-Android-Cert": CERT_HEX,
    })
    assert code == 200, f"challenge failed: {body[:200]}"
    challenge = json.loads(body)["challenge"]
    global NONCE
    NONCE = base64.urlsafe_b64encode(challenge.encode()).decode().rstrip("=")
    print("[1/3] challenge ok")

    # 2. integrity token via frida on the donor phone
    js = MINT_JS_SRC
    js = re.sub(r'setNonce\("[^"]*"\)|setNonce\(UUID\.randomUUID\(\)\.toString\(\)\)',
                'setNonce("' + challenge + '")', js)
    open("_mint_tmp.js", "w").write(js)
    out = subprocess.run(
        ["frida", "-q", "-H", DONOR_IP, "-f", PACKAGE, "-l", "_mint_tmp.js"],
        capture_output=True, text=True, timeout=120).stdout
    m = re.search(r"=== INTEGRITY_TOKEN_START ===(.+?)=== INTEGRITY_TOKEN_END ===", out)
    assert m, f"mint failed:\n{out[-400:]}"
    jws = m.group(1).strip()
    print(f"[2/3] integrity jws ok ({len(jws)} bytes)")

    # 3. exchange
    url = (f"https://firebaseappcheck.googleapis.com/v1/projects/{PROJECT}/"
           f"apps/{APP_ID}:exchangePlayIntegrityToken?key={API_KEY}")
    code, body = http(url, json.dumps({"playIntegrityToken": jws}).encode(), {
        "Content-Type": "application/json",
        "X-Android-Package": PACKAGE,
        "X-Android-Cert": CERT_HEX,
    })
    assert code == 200, f"exchange failed: {body[:200]}"
    token = json.loads(body)["token"]
    open(TOKEN_FILE, "w").write(token)
    print(f"[3/3] appcheck token ok ({len(token)} bytes) -> {TOKEN_FILE}")

def login_headers():
    h = dict(LOGIN_HEADERS)
    h["X-Firebase-AppCheck"] = open(TOKEN_FILE).read().strip()
    return h

def send():
    url = "https://cerberus.ather.io/api/v2/req/9a11"
    body = json.dumps({"email": "", "contact_no": PHONE, "is_mobile_login": True,
                       "country_code": COUNTRY,
                       "notification_medium": {"whatsapp": False, "sms": True}}).encode()
    code, body = http(url, body, login_headers())
    print(f"send-OTP HTTP {code}: {body[:120]}")
    assert code == 200, "OTP send failed"

def verify(otp):
    url = "https://cerberus.ather.io/api/v2/req/9a12"
    body = json.dumps({"email": "", "contact_no": PHONE, "userOtp": otp,
                       "is_mobile_login": True, "country_code": COUNTRY}).encode()
    code, body = http(url, body, login_headers())
    print(f"verify HTTP {code}")
    assert code == 200, f"verify failed: {body[:200]}"
    d = json.loads(body)
    session = {"token": d["token"], "phone": PHONE, "display_name": DISPLAY_NAME}
    # vehicle uuid (optional but required by the importer's validity check)
    url2 = "https://cerberus.ather.io/api/v2/auth/user/scooters/firebase-dbs"
    code2, body2 = http(url2, None, {"Authorization": "Bearer " + d["token"],
                                     "Accept": "application/json"})
    if code2 == 200:
        shards = json.loads(body2).get("shardDetails", [])
        if shards:
            session["vehicle_uuid"] = shards[0]["scooter_uuid"]
            print("vehicles:", [(s["scooter"], s["scooter_uuid"][:8]) for s in shards])
    json.dump(session, open(SESSION_OUT, "w"))
    print(f"[+] session written -> {SESSION_OUT} (token len {len(d['token'])})")

def push():
    out = subprocess.run(["adb", "devices"], capture_output=True, text=True).stdout
    devs = [l.split()[0] for l in out.splitlines() if l.strip().endswith("device")]
    pixel = [d for d in devs if DONOR_IP.split(":")[0] not in d]
    serial = pixel[0] if pixel else devs[0]
    print("pushing to", serial)
    subprocess.run(["adb", "-s", serial, "push", SESSION_OUT,
                    "/sdcard/Android/data/io.ather.pro/files/ather_session.json"], check=True)
    subprocess.run(["adb", "-s", serial, "shell", "am", "force-stop", "io.ather.pro"], check=True)
    subprocess.run(["adb", "-s", serial, "shell",
                    "monkey -p io.ather.pro -c android.intent.category.LAUNCHER 1"],
                   capture_output=True)
    print("[+] Athr+ restarted — it imports the file and deletes it")

if __name__ == "__main__":
    cmd = sys.argv[1] if len(sys.argv) > 1 else ""
    if cmd == "mint": mint()
    elif cmd == "send": send()
    elif cmd == "verify": verify(sys.argv[2])
    elif cmd == "push": push()
    else: print(__doc__)
