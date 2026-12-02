/*
 * appcheck-full.js — the complete official-SDK flow, executed from inside
 * the official app on the device:
 *
 *   1. POST generatePlayIntegrityChallenge  (device network stack)
 *   2. requestIntegrityToken(nonce=challenge) via Play Integrity API
 *   3. POST exchangePlayIntegrityToken {"playIntegrityToken": jws}
 *   → prints the AppCheck token
 *
 *   frida -H 127.0.0.1:38042 -N com.athermobileapp -l appcheck-full.js
 */

'use strict';

const PROJECT = '435146131305';
const APP_ID = '1:435146131305:android:4a05ee58548d3740';
const API_KEY = '<ATHER_API_KEY — extract from the official app with apktool, see LOGIN-WALL.md>';
const CERT_HEX = '385607F06926CED3C0630914BC6B78AC2BA99211';

function httpPost(url, body, extraHeaders) {
  if (!extraHeaders) extraHeaders = {};
  const URL_ = Java.use('java.net.URL');
  console.log('[d] httpPost ' + url.substring(0, 60));
  const u = URL_.$new(url);
  
  const conn = Java.cast(u.openConnection(), Java.use('java.net.HttpURLConnection'));
  
  conn.setDoOutput(true);
  conn.setRequestProperty('Content-Type', 'application/json');
  conn.setRequestProperty('X-Android-Package', 'com.athermobileapp');
  conn.setRequestProperty('X-Android-Cert', CERT_HEX);
  for (let k in extraHeaders) conn.setRequestProperty(k, extraHeaders[k]);
  if (body) {
    const bytes = Java.use('java.lang.String').$new(body).getBytes('UTF-8');
    const out = conn.getOutputStream();
    out.write(bytes);
    out.close();
  }
  const code = conn.getResponseCode();
  const stream = code < 400 ? conn.getInputStream() : conn.getErrorStream();
  const reader = Java.use('java.io.BufferedReader').$new(
    Java.use('java.io.InputStreamReader').$new(stream, 'UTF-8'));
  let line, all = '';
  while ((line = reader.readLine()) !== null) all += line;
  reader.close();
  return { code: code, body: all };
}

Java.perform(function () {
  setTimeout(function () {
    try {
        // ---- 1. challenge ----
        const chUrl = 'https://firebaseappcheck.googleapis.com/v1/projects/' + PROJECT +
          '/apps/' + APP_ID + ':generatePlayIntegrityChallenge?key=' + API_KEY;
        const ch = httpPost(chUrl, '{}');
        console.log('[i] challenge HTTP ' + ch.code);
        if (ch.code !== 200) {
          console.log(ch.body);
          return;
        }
        const challenge = JSON.parse(ch.body).challenge;
        const base64UrlNonce = challenge; // raw challenge = nonce (official SDK behavior)
        console.log('[+] challenge ok (len ' + challenge.length + ')');

        // ---- 2. integrity token ----
        const ActivityThread = Java.use('android.app.ActivityThread');
        const ctx = ActivityThread.currentApplication().getApplicationContext();
        const Factory = Java.use('com.google.android.play.core.integrity.IntegrityManagerFactory');
        console.log('[i] factory ok');
        const manager = Factory.create(ctx);
        console.log('[i] manager ok: ' + manager);
        const Builder = Java.use('com.google.android.play.core.integrity.am');
        const request = Builder.$new().setNonce(base64UrlNonce).setCloudProjectNumber(
          Java.use('java.lang.Long').parseLong(PROJECT)).build();
        const task = manager.requestIntegrityToken(request);
        const Tasks = Java.use('com.google.android.gms.tasks.Tasks');
        console.log('[i] awaiting task…');
        const response = Java.cast(Tasks.await(task),
          Java.use('com.google.android.play.core.integrity.aq'));
        console.log('[i] response: ' + response);
        const jws = String(response.token());
        console.log('[+] integrity jws (len ' + jws.length + ')');

        // ---- 3. exchange ----
        const exUrl = 'https://firebaseappcheck.googleapis.com/v1/projects/' + PROJECT +
          '/apps/' + APP_ID + ':exchangePlayIntegrityToken?key=' + API_KEY;
        const ex = httpPost(exUrl, JSON.stringify({ playIntegrityToken: jws }));
        console.log('[i] exchange HTTP ' + ex.code);
        if (ex.code !== 200) {
          console.log(ex.body);
          return;
        }
        const token = JSON.parse(ex.body).token;
        console.log('=== APPCHECK_TOKEN_START ===');
        console.log(token);
        console.log('=== APPCHECK_TOKEN_END ===');

        // ---- scripted OTP send (9a11) with the fresh token ----
        const loginUrl = 'https://cerberus.ather.io/api/v2/req/9a11';
        const loginConn = Java.use('java.net.URL').$new(loginUrl).openConnection();
        const lc = Java.cast(loginConn, Java.use('java.net.HttpURLConnection'));
        lc.setDoOutput(true);
        lc.setRequestProperty('Content-Type', 'application/json; charset=UTF-8');
        lc.setRequestProperty('Accept', 'application/json');
        lc.setRequestProperty('Source', 'ATHER_APP/13.5.1');
        lc.setRequestProperty('X-Platform', 'Android');
        lc.setRequestProperty('X-Platform-Version', '14');
        lc.setRequestProperty('X-Device-Info', 'POCO M2 Pro');
        lc.setRequestProperty('User-Agent', 'Ather/13.5.1 android/12 (POCO M2 Pro)');
        lc.setRequestProperty('X-Firebase-AppCheck', token);
        const lbody = JSON.stringify({ email: '', contact_no: '9000000000',
          is_mobile_login: true, country_code: 'IN',
          notification_medium: { whatsapp: false, sms: true } });
        const lbytes = Java.use('java.lang.String').$new(lbody).getBytes('UTF-8');
        const lout = lc.getOutputStream();
        lout.write(lbytes); lout.close();
        console.log('[i] OTP send HTTP ' + lc.getResponseCode());
        const lstream = lc.getResponseCode() < 400 ? lc.getInputStream() : lc.getErrorStream();
        const lr = Java.use('java.io.BufferedReader').$new(
          Java.use('java.io.InputStreamReader').$new(lstream, 'UTF-8'));
        let ll, lall = '';
        while ((ll = lr.readLine()) !== null) lall += ll;
        lr.close();
        console.log('[i] OTP response: ' + lall.substring(0, 300));
    } catch (e) {
      console.log('[-] ' + e);
    }
  }, 1500);
});
