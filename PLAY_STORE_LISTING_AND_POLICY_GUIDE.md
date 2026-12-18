# Google Play Console — Store Listing, Permissions & Verification Guide (Vash AI)

Package ID: `com.max.assistant`  
App Name: `Vash AI`  
Version: `1.0` (`versionCode = 1`, `targetSdk = 35`)  
Privacy Policy: `https://novavoiceassistant.com/privacy-policy`  
Terms of Service: `https://novavoiceassistant.com/terms`

---

## 1. Store Listing Copy (Ready to Paste)

### App Name (Max 30 chars)
`Vash AI — Voice Assistant`

### Short Description (Max 80 chars)
`Hands-free AI voice companion (Max & Nova) for calls, apps, vision & daily tasks`

### Full Description (Max 4000 chars)
```text
Meet Vash AI — your personal, voice-first AI companion powered by Max & Nova. Designed for fast, natural hands-free productivity in Hinglish, Hindi, English, and multiple languages.

KEY FEATURES
• Natural Voice Conversations: Talk hands-free with Max or switch to Nova anytime with wake-word detection or one tap.
• Hands-Free Calling & Messaging: Ask your assistant to place calls, announce incoming callers, read notifications aloud, or send SMS/WhatsApp messages.
• Smart App & Device Control: Open installed apps, toggle flashlight, adjust volume/brightness, set reminders/alarms, and check live weather or system info by voice.
• Live Camera & Screen Assistance: Get instant spoken answers about what is on your screen or in front of your camera.
• Driving & Safety Tools: Voice-assisted driving replies, Find My Device phrase alert, and Emergency SOS shortcut for trusted contacts.
• Multilingual Support: Seamless support across Hinglish, Hindi, English, and regional/global languages.

PLANS & ACCESS
• Free Plan: Daily voice credits with essential tools (Torch & Web Search).
• Basic, Standard & Max Plans: Unlock unlimited talk, full device & app automation tools, live vision, and dual Max × Nova AI personas.

PRIVACY & CONTROL
• You control which permissions and tools are enabled in Settings.
• In-app Account Deletion and Data Reset are available anytime under Settings.
• Privacy Policy: https://novavoiceassistant.com/privacy-policy
```

---

## 2. Sensitive Permissions & Play Console Declarations

Google Play reviewers manually verify sensitive permissions. Use these exact justifications in **App Content -> App Permissions**:

### A. AccessibilityService API (`BIND_ACCESSIBILITY_SERVICE`)
- **Is your app an accessibility tool?** No — declare **Voice-assisted hands-free device control & dictation** (or only include if required for Play review; ensure you upload a short 30–60s unlisted YouTube demo video showing the user giving a voice command like *"Type hello"* or *"Scroll down"*).
- **Justification**:
  > Vash AI is a voice-first assistant. The AccessibilityService (`MJAccessibilityService`) is strictly opt-in and used only after explicit user consent to perform user-initiated hands-free actions such as voice dictation/typing into messaging fields, reading on-screen text aloud upon request, and navigating UI controls for users who cannot touch the screen (e.g., while driving). It never runs silently without user intent and never collects or transmits screen data to third parties.

### B. `QUERY_ALL_PACKAGES`
- **Justification**:
  > Vash AI includes a voice-activated App Launcher tool ("Open WhatsApp", "Launch Spotify", "Open YouTube"). Querying installed launcher packages is required to resolve the spoken app name to its installed package intent on the user's device.

### C. `RECORD_AUDIO` & `FOREGROUND_SERVICE_MICROPHONE`
- **Justification**:
  > Core functionality of Vash AI is a hands-free voice assistant. The microphone and foreground service allow wake-word detection and live voice conversations even when the screen is off or another app is open, with a persistent system notification always visible.

### D. `CAMERA` & `FOREGROUND_SERVICE_CAMERA`
- **Justification**:
  > Used only when the user explicitly activates Live Vision / Camera Q&A to describe objects, text, or scenes in front of the camera.

### E. `BIND_NOTIFICATION_LISTENER_SERVICE`
- **Justification**:
  > Used only when enabled by the user to announce incoming notifications hands-free (e.g., messages while driving).

### F. Phone / Call / Contacts / SMS (`READ_CONTACTS`, `CALL_PHONE`, `READ_PHONE_STATE`, `ANSWER_PHONE_CALLS`, `READ_CALL_LOG`, `SEND_SMS`, `READ_SMS`)
- **Justification**:
  > Used strictly for user-requested voice calling ("Call Mom"), incoming caller name announcement, hands-free call answer/reject when enabled in Settings, and user-triggered Emergency SOS SMS to user-selected emergency contacts.
- **IMPORTANT Play Store Tip**: Google Play is very strict about `READ_CALL_LOG` and `SEND_SMS` / `READ_SMS`. If Play Console rejects `READ_CALL_LOG` or `READ_SMS` because Vash AI is not the user's default Phone/SMS handler, you can either complete the **Default Assistant / Call Screening** declaration OR remove `READ_CALL_LOG` / `READ_SMS` from `AndroidManifest.xml` (caller ID via `PHONE_STATE` + `READ_CONTACTS` and `Intent(Intent.ACTION_SENDTO)` for SMS do not require sensitive SMS/Call Log permissions).

---

## 3. Data Safety Form Answers

- **Does your app collect or share any required user data types?** **Yes**
- **Is all user data collected encrypted in transit?** **Yes** *(Note: Before production release, point `AppConfig.SERVER_BASE_URL` to HTTPS with an SSL certificate — e.g. `https://api.novavoiceassistant.com` — instead of `http://89.116.134.248:8000` so all traffic is encrypted in transit!)*
- **Do you provide a way for users to request that their data is deleted?** **Yes** (In-app under **Settings -> Delete Account**).
- **Data types collected**:
  - **Personal Info**: Name, Email Address (Account management & personalization)
  - **Audio**: Voice & audio recordings (App functionality — processed live for voice responses; not sold or used for ads)
  - **Purchase History**: Subscription tier & Razorpay payment reference (Account management & subscription access)
  - **Device IDs**: Single-device session lock identifier (Fraud prevention & security)

---

## 4. Pre-Upload Release Checklist

1. **HTTPS for Backend (`AppConfig.SERVER_BASE_URL`)**:
   - Switch `http://89.116.134.248:8000` to HTTPS (e.g. via Nginx + Let's Encrypt SSL on your domain) before submitting to Play Console, and set `android:usesCleartextTraffic="false"` in `AndroidManifest.xml` for maximum security compliance.
2. **Release Signing & `.aab` Build**:
   - In Android Studio: **Build > Generate Signed Bundle / APK > Android App Bundle (.aab)**.
   - Keep your upload keystore `.jks` file backed up safely.
3. **App Access (Play Console Reviewer Account)**:
   - Under **App Content -> App Access**, provide a Google test account (or note *"Sign in with any Google account"*), and mention how reviewers can test both **Free Plan** and **Max Plan** (or keep a test Google account upgraded to Max Plan in Firebase).
4. **Target Audience & Ads**:
   - Target age: **18+** (or **13+**) — NOT directed at children.
   - Contains Ads: **No**.
5. **Financial Features / Payments**:
   - Note that Razorpay is used for external/server-verified subscriptions; if Play Console requires Google Play Billing for digital AI subscriptions in your target region, review Play's Payments policy for India / Global distribution.
