<div align="center">

<img src="logo.svg" width="128" height="128" alt="Horizon Timer Widget for Alexa" />

# Horizon Timer Widget for Alexa

A clean, fast, ad-free **Android home screen widget** built with Jetpack Compose — designed to show live-ticking **Amazon Alexa countdown timers**, finish times, and Echo device names.

**100% Free & Open Source · No Extra Server Required · No Ads or Telemetry · Local Session Storage · Android 8.0+**

</div>

---

## Everything Included — Free, Out of the Box

Every feature in Horizon Timer Widget for Alexa is unlocked from day one with no subscriptions, no third-party bridges, and no tracking:

- **Live Countdowns** — Displays up to 3 active Alexa timers ticking down every second natively via Android `Chronometer` with zero battery drain.
- **Finish Time & Device Name** — Shows each timer's label, the Echo device it's running on (e.g., `Bedroom`, `Front room`), and the exact finish time right next to the countdown (e.g., `4:00:00 / 12:36`), automatically matching your 12h/24h system clock.
- **Standalone Amazon Sign-In** — Sign in directly to your Amazon region (`US`, `UK`, `CA`, `DE`, `FR`, `IT`, `ES`, `AU`, `IN`, `JP`) without needing Home Assistant or an external server.
- **Paused & Multi-Timer Support** — Clearly distinguishes running vs. paused timers and shows an overflow count when more than 3 timers are active.
- **One-Tap Refresh & Configurable Sync** — Tap the refresh icon directly on the widget for instant updates, or pick a background sync interval (`1m`, `2m`, `5m`, `15m`).
- **Demo Mode & One-Tap Pinning** — Preview sample timers on your home screen before signing in, and pin the widget directly from the companion app.
- **Pixel Watch / Wear OS Companion** — Includes a Wear OS app, live-ticking Tile, and Watch Face Complication synced automatically from the phone app over Google's Wear OS Data Layer, with phone-side controls for tile timer limit, Echo device names, and finish times.
- **Manual GitHub Update Checker** — Check for newer releases from the **About** screen only when you tap **Check for Updates** — never automatically in the background.

---

## Download & Setup

1. Download the latest APK from [**Releases**](https://github.com/darkside281/Horizon-Timer-Widget-for-Alexa/releases/latest) and sideload it on your Android device.
2. Open **Horizon Timer Widget for Alexa**, select your **Amazon Region**, and tap **Sign In to Amazon** (tap **Verify & Save** once signed in if it doesn't auto-save).
3. Tap **Add Widget to Home Screen** (or long-press your home screen → **Widgets** → **Horizon Timer Widget for Alexa**).

---

## Building from Source

Requires **Android SDK (API 36)** and **JDK 17**:

```bash
./gradlew :app:assembleDebug :wear:assembleRelease
```

The phone APK is generated at `app/build/outputs/apk/debug/app-debug.apk` and the Wear OS APK at `wear/build/outputs/apk/release/wear-release.apk`.

---

## Notes & Disclaimer

- **Echo / Speaker Timers Only:** Uses Alexa's internal `/api/notifications` endpoint, which syncs timers running on Echo and Alexa speaker devices. Timers created locally on the phone's Alexa app ("This Device") are not exposed by Amazon on this endpoint.
- **Privacy:** Your Amazon session cookies are stored strictly locally on your device and are only sent to Amazon's Alexa endpoints.
- **Trademark Disclaimer:** Amazon and Alexa are trademarks of Amazon.com, Inc. or its affiliates. This is an unofficial, independent open-source project and is not affiliated with, sponsored, or endorsed by Amazon.
