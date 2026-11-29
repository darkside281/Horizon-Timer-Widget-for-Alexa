# Horizon Timer Widget for Alexa

An unofficial Android home screen widget and companion app that displays the current time alongside live-ticking countdown timers, finish times, and Echo device names for Alexa.

## Features
- **Home screen widget**: Current time in the top-right corner (`TextClock`), live countdowns (`Chronometer` in countdown mode), finish time (`4:00:00 / 12:36`), Echo device name (e.g., `Bedroom`, `Front room`), paused timer status, and one-tap refresh.
- **Standalone Amazon sign-in**: Sign in to your Amazon region (`US`, `UK`, `CA`, `DE`, `FR`, `IT`, `ES`, `AU`, `IN`, `JP`) directly in the app; session cookies stay locally on your device.
- **Configurable sync & Demo Mode**: Choose a background sync interval (`1m`, `2m`, `5m`, `15m`) or toggle Demo Mode to preview sample timers on your home screen.

## Building
Requires **Android SDK (API 36)** and **JDK 17**:

```bash
./gradlew assembleDebug
```

The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

## Disclaimer
- Amazon and Alexa are trademarks of Amazon.com, Inc. or its affiliates. This is an unofficial, independent open-source project and is not affiliated with, sponsored, or endorsed by Amazon.
- Uses Alexa's internal `/api/notifications` endpoint, which syncs timers running on Echo / Alexa speaker devices (timers set locally on the phone Alexa app are not included by Amazon).
