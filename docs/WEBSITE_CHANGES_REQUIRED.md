# Required & Optional Website Changes (`arstarcom.vercel.app`)

> **Important:** Production (`https://arstarcom.vercel.app`) has **not** been modified. This document separates the website-side changes needed in `musagibemi9-beep/social-media-brandmind` to complete verified Android App Links and optional mobile enhancements once approved and deployed.

---

## 1. Required for Verified Android App Links (Magic Links, OAuth Return, Brand Kits, Smart Links)

The Android app declares verified HTTPS App Links (`android:autoVerify="true"`) in `app/src/main/AndroidManifest.xml` for:
- `https://arstarcom.vercel.app/auth/` (Supabase email confirmation, magic links, password reset, OAuth return)
- `https://arstarcom.vercel.app/dashboard`
- `https://arstarcom.vercel.app/kit/`
- `https://arstarcom.vercel.app/l/`

Currently, `https://arstarcom.vercel.app/.well-known/assetlinks.json` returns **HTTP 404**. Until this file is published over HTTPS with `Content-Type: application/json` (no redirects), Android will **not** auto-verify App Links and email/browser links may open in Chrome instead of returning directly to the ARSTARCOM Android app.

### Action in the Next.js Repository (`public/.well-known/assetlinks.json`)

Add `public/.well-known/assetlinks.json` containing the SHA-256 certificate fingerprint(s) of your **release signing key** (and **Google Play App Signing** certificate if publishing to Play):

```json
[
  {
    "relation": ["delegate_permission/common.handle_all_urls"],
    "target": {
      "namespace": "android_app",
      "package_name": "com.aistudio.arstarcom.qzxvkm",
      "sha256_cert_fingerprints": [
        "<REPLACE_WITH_RELEASE_KEYSTORE_SHA256_FINGERPRINT>"
      ]
    }
  }
]
```

Extract your release keystore SHA-256 fingerprint locally using:
```bash
keytool -list -v -keystore /path/to/your-release.keystore -alias <your-key-alias>
```
Copy the `SHA256:` value (uppercase hex pairs separated by colons). If you enroll in Google Play App Signing, add the **App signing key certificate** SHA-256 from Play Console (`Setup -> App signing`) to the same `sha256_cert_fingerprints` array.

### Verification on a Real Android 12+ Device
After deploying `assetlinks.json` to production:
```bash
adb shell pm get-app-links com.aistudio.arstarcom.qzxvkm
```
Confirm `arstarcom.vercel.app: verified`.

---

## 2. Required for End-to-End Google Sign-In Return from System Browser

Google (`accounts.google.com`, `accounts.youtube.com`, `oauth2.googleapis.com`) and Apple (`appleid.apple.com`) prohibit sign-in inside embedded Android WebViews (`disallowed_useragent`). The Android app therefore opens these providers in Chrome Custom Tabs.

**Important Session Boundary:** Chrome Custom Tabs and Android `WebView` maintain **separate cookie jars**.
- If a user completes Google Sign-In in Chrome Custom Tabs, the Supabase auth cookie is set inside Chrome—not automatically inside the embedded `WebView`.
- To complete a seamless round-trip back into the Android app's WebView session after Google Sign-In:
  1. Publish `/.well-known/assetlinks.json` (Section 1 above) so the `/auth/callback` or `/auth/confirm` HTTPS redirect can re-enter the Android app directly via verified App Links.
  2. Configure the Supabase OAuth callback / mobile handoff flow so the one-time PKCE authorization code (`?code=...`) is exchanged inside the receiving app context (or via a short-lived single-use server exchange token on `/auth/callback`) rather than relying solely on cookies set in Chrome.
  3. Test the full round-trip on a physical Android device before claiming Google Sign-In or email magic links work end-to-end.

---

## 3. Optional: Progressive Web App Metadata

Currently `https://arstarcom.vercel.app/manifest.json` and `/manifest.webmanifest` return **404**. Adding `public/manifest.webmanifest` (with Sapphire `#0F52BA` theme color, Pearl `#F5F8FC` background color, and the official ARSTARCOM Orbital Star icon) improves browser/install metadata across web and mobile browsers.

---

## 4. Optional: Live In-WebView Camera / Microphone Access

Production currently sends:
```http
permissions-policy: camera=(), microphone=(), geolocation=()
```
Because of this response header, `getUserMedia()` cannot capture live video/audio inside web pages on mobile or desktop. Selecting existing photos/videos or capturing via Android's native Photo Picker / SAF file chooser works without changing this header. Only relax `camera=(self)` if you explicitly decide to enable in-page live camera capture in the future.
