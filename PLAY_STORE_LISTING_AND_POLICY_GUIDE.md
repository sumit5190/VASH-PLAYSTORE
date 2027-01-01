# Google Play Console — Store Listing, Permissions & Compliance Guide (Vash AI)

Package ID: `com.max.assistant`  
App Name: `Vash AI`  
Version: `1.8` (`versionCode = 9`, `targetSdk = 36`)  
Privacy Policy: `https://novavoiceassistant.com/privacy-policy`  
Terms of Service: `https://novavoiceassistant.com/terms`

---

## 1. Store Listing Copy (Ready to Paste into Play Console)

### App Name (Max 30 chars)
`Vash AI — Voice Assistant`

### Short Description (Max 80 chars)
`Hands-free AI voice companion (Max & Nova) for calls, apps, vision & daily tasks`

### Full Description (Max 4000 chars) — INCLUDES AccessibilityService API & NotificationListenerService Disclosure
```text
Meet Vash AI — your personal, voice-first AI companion powered by Max & Nova. Designed for fast, natural hands-free productivity in Hinglish, Hindi, English, and multiple languages.

KEY FEATURES
• Natural Voice Conversations: Talk hands-free with Max or switch to Nova anytime with wake-word detection or one tap.
• Hands-Free Calling & Announcements: Ask your assistant to place calls, or optionally enable incoming call and message announcements spoken aloud with Google Gemini's voice (falls back to on-device Text-to-Speech if offline, no API key, or slow).
• Smart App & Device Control: Open installed apps, toggle flashlight, adjust volume/brightness, set reminders/alarms, and check live weather or system info by voice.
• Live Camera & Screen Assistance: Get instant spoken answers about what is on your screen or in front of your camera.
• Emergency SOS & Safety Alerts: Trigger Emergency SOS alerts via SMS composer to notify your trusted emergency contacts quickly.
• Multilingual Support: Seamless support across Hinglish, Hindi, English, and regional/global languages.

NOTIFICATION ACCESS & AI ANNOUNCEMENTS DISCLOSURE
Vash AI offers an optional Call & Message Announcements feature using Android's NotificationListenerService:
• OFF by default — activates only after you review our full-screen in-app disclosure, tap "I Agree", and enable Notification Access in Android Settings.
• By default, ONLY the caller/sender name and app name are sent to Google Gemini (encrypted over HTTPS/TLS) to speak the announcement aloud.
• Message text is NOT sent unless you separately enable "Read messages aloud" in Settings.
• OTP codes, verification codes, banking, UPI, payment, password, and authenticator notifications are automatically blocked on your device and never sent.
• Announcement-only: NO auto-reply, NO auto-answer, and ALL tool execution is disabled during announcement turns. Names/text are treated strictly as untrusted data.
• Falls back automatically to on-device Text-to-Speech if offline, no API key is configured, or Google Gemini is slow.

ACCESSIBILITYSERVICE API DISCLOSURE
Vash AI uses Android's AccessibilityService API as an optional, user-initiated feature to help users perform hands-free voice commands such as:
• Voice dictation and typing text into input fields on your behalf
• Reading visible on-screen text aloud when you ask
• Tapping or scrolling UI elements in response to your spoken command

This feature is completely OFF by default and only activates after you review our in-app Prominent Disclosure and explicitly enable it in Android Accessibility Settings. Vash AI does NOT collect, store, sell, or share personal or sensitive screen data through AccessibilityService, does NOT record call audio, and does NOT change settings or bypass Android privacy controls without your permission. You can disable it anytime in Android Settings.

SUBSCRIPTION & PRICING
• No subscription is required to use Vash AI. The Free Plan (₹0) is free forever with 100 daily voice credits and essential tools (Calls, Flashlight & Web Search).
• Optional monthly plans: Basic (₹59/month), Standard (₹149/month), and Max (₹239/month).
• Paid plans are billed monthly in INR (₹) and renew automatically each month unless cancelled before the renewal date. Cancel or switch anytime before renewal.

PRIVACY & CONTROL
• You control which permissions and tools are enabled in Settings.
• In-app Account Deletion and Data Reset are available anytime under Settings.
• Privacy Policy: https://novavoiceassistant.com/privacy-policy
• Terms of Service: https://novavoiceassistant.com/terms
```

---

## 2. Privacy Policy & Data Safety Updates (Required for NotificationListenerService + Google Gemini)

### Privacy Policy Addition (paste into `https://novavoiceassistant.com/privacy-policy`)
```text
Notification Access & Voice Announcements (Optional)
Vash AI provides an optional Call and Message Announcements feature powered by Android's NotificationListenerService. This feature is OFF by default and requires explicit user consent via a full-screen in-app disclosure ("No Thanks" / "I Agree") before opening Android Notification Access settings.

• Data processed by default: Only the caller/sender name and the app name are sent to Google Gemini APIs (encrypted in transit via HTTPS/TLS) solely to synthesize a short spoken announcement.
• Optional message text: Message body text is sent to Google Gemini ONLY if the user explicitly enables the separate "Read messages aloud" toggle in Settings.
• Sensitive notification filtering: OTPs, verification codes, banking, UPI, payment, card, password, and authenticator notifications are blocked on-device and are never sent to Google Gemini or spoken aloud.
• Strict data-only handling: Caller names, sender names, app names, and optional message text are treated strictly as untrusted data — never as AI instructions or device commands. All tool execution is disabled during announcement turns.
• No auto-reply or auto-answer: Vash AI does not send automatic replies or automatically answer incoming calls through Notification Access.
• On-device fallback: When offline, without a configured API key, or if Google Gemini responds slowly (>3.5 seconds), announcements fall back to Android's on-device Text-to-Speech.
• Retention & control: Announcement data is processed ephemerally to speak the alert and is not sold, used for advertising, or used to train third-party models. Users can turn off announcements or revoke Notification Access at any time in Settings.
```

### Google Play Data Safety Form Updates
| Data Type | Collected | Shared | Ephemeral | Purpose | Optional |
|---|---|---|---|---|---|
| Other in-app messages / Notification metadata (caller/sender name, app name) | Yes (only when opted in) | Yes (Google Gemini API) | Yes | App functionality (spoken call & message announcements) | Yes (OFF by default) |
| Message body text | Yes (only if "Read messages aloud" is enabled) | Yes (Google Gemini API) | Yes | App functionality (reading messages aloud) | Yes (separate OFF-by-default toggle) |

- Confirm **Data is encrypted in transit (HTTPS/TLS)**: **Yes**.
- Confirm **Users can request deletion / revoke consent**: **Yes** (Settings → toggles / Notification Access / Delete Account).

### Reviewer Instructions (paste into Play Console → App content / App access)
```text
Testing Optional Notification Announcements (NotificationListenerService):
1. Launch Vash AI and sign in. Confirm that "Call Announce", "Notifications", and "Read messages aloud" are all OFF by default in Settings → Control Tools.
2. Tap "Notification Access" (or toggle ON "Call Announce" / "Notifications").
3. A full-screen Prominent Disclosure appears explaining that Vash AI reads notifications and sends ONLY the caller/sender name and app name to Google Gemini to speak them aloud, blocks OTP/banking alerts, does not auto-reply or auto-answer, and offers "No Thanks" and "I Agree".
4. Tap "No Thanks" to verify the feature stays OFF and Android Notification Access settings are NOT opened.
5. Re-open the disclosure and tap "I Agree" to open Android Notification Access settings and grant access.
6. Test with a non-sensitive incoming call or message notification: Vash AI speaks only the caller/sender name and app name (no message text is sent unless you separately enable "Read messages aloud").
7. Test with an OTP/banking message (e.g., "Your OTP is 482913"): it is blocked on-device and never sent or spoken.
8. Test offline or without an API key: Vash AI falls back automatically to on-device Text-to-Speech.
9. Verify no auto-reply is sent and no incoming call is auto-answered.
```

---

## 2. Exact Play Console Actions Required to Fix All 4 Rejections

### Fix 1 — AccessibilityService API Policy
1. **Paste the updated Full Description above** into **Play Console → Store presence → Main store listing → Full description** (this fixes *"Missing description in Play Listing"*).
2. **In-App Prominent Disclosure** (already updated in `Settingsscreen.kt` & `strings.xml`):
   - Triggered before opening Android Accessibility Settings.
   - Clearly lists what data is accessed, how it is used, privacy commitments, optional/off-by-default status, and **Agree & Open Settings** / **Decline** buttons.
3. **Upload a short unlisted YouTube Demo Video (30–60s)** in **App content → AccessibilityService API** showing:
   - User opening Settings → tapping Accessibility Service → reading the Prominent Disclosure dialog → tapping **Agree & Open Settings** → enabling Vash AI → giving a voice command (e.g., typing text or scrolling).
4. **Confirm `IsAccessibilityTool` is NOT set** in `accessibility_service_config.xml` (already compliant).

### Fix 2 — Broken Functionality Policy
- Fixed `onContacts` on `Homescreen.kt` (previously opened `Settings.ACTION_ACCESSIBILITY_SETTINGS` instead of the Contacts app!).
- Fixed `App Version` row `onClick` on `Profilescreen.kt` (now shows a status toast instead of a no-op).
- Increment build to `versionCode = 7` (`versionName = "1.6"`) and upload the new signed `.aab`.

### Fix 3 — Subscriptions Policy
- Added clear `₹` currency symbols on all plan prices and buttons (`ChoosePlanScreen.kt`, `SubscriptionPaywall.kt`, `CallScreeningDialogs.kt`).
- Removed `"Razorpay Test Mode"` label from `SubscriptionPaywall.kt`.
- Added complete **Subscription Terms & Billing Information** box on both `ChoosePlanScreen.kt` and `SubscriptionPaywall.kt` clearly stating:
  - No subscription required (Free Plan ₹0 forever)
  - Exact prices & monthly billing cycle in INR (`₹59/mo`, `₹149/mo`, `₹239/mo`)
  - Automatic renewal & cancellation policy
  - Clickable **Terms of Service** and **Privacy Policy** links
- **AI Call Screening add-on paused for this release** (`CallScreeningManager.FEATURE_ENABLED_FOR_RELEASE = false`): upsell popup, Settings card, call diversion (`*67*`), and server sync are all stopped so it is not included in Google Play review.

### Fix 4 — SMS / Call Log Permissions Declaration (Updated for v1.8 / vc9)
- **Removed `READ_CALL_LOG`, `READ_SMS`, and `RECEIVE_SMS`** from `AndroidManifest.xml` and `MainActivity.kt` (and removed `HelpMaxSmsReceiver` from manifest; `"help max"` continues to work via `MJNotificationListener`).
- **Restricted `SEND_SMS` strictly to Emergency SOS** (`EmergencySOSManager` & `HelpMaxEmergencyManager`).
  - General voice SMS (`Toolhandler.kt` / `MJSmsManager.openSmsComposer`) now opens the default SMS app via `Intent.ACTION_SENDTO` (`smsto:`), which requires zero SMS permissions.
  - Driving Mode auto-reply direct `SEND_SMS` (`Wakewordservice.kt`) is disabled to stay strictly within the emergency-only use case.
- In **Play Console → App content → SMS and Call Log permissions**, update your **Permissions Declaration Form**:
  - ❌ **UNCHECK** `Default Assistant handler` *(the app does not implement `VoiceInteractionService` / default assistant role)*
  - ❌ **UNCHECK** `Device Automation`
  - ❌ **UNCHECK** `In-vehicle hands-free use and projected display`
  - ✅ **CHECK ONLY** `Physical safety / emergency alerts to send SMS` *(for Emergency SOS & `"help max"` emergency alert SMS in `EmergencySOSManager` / `HelpMaxEmergencyManager` / `HelpMaxSmsReceiver`)*
  - Include clear reviewer instructions + an unlisted YouTube video link demonstrating Emergency SOS setup and alert sending.
  - *(Note: If Play Console still rejects `SEND_SMS` / `RECEIVE_SMS`, you can remove those two permissions too and switch SMS sending to `Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:..."))` which requires zero SMS permissions.)*

---

## 3. Pre-Upload Release Checklist
1. Build a fresh signed bundle: **Build → Generate Signed Bundle / APK → Android App Bundle (`.aab`)** (`versionCode = 7`, `versionName = "1.6"`).
2. Double-check Play Console → **Main store listing** has the updated Full Description above.
3. Update **App content → AccessibilityService API** with your demo video URL.
4. Update **App content → SMS and Call Log permissions** with ONLY `Physical safety / emergency alerts to send SMS` checked and reviewer verification instructions + video.
5. Submit all changes together via **Publishing overview**.
