# CYPHER

A personal JARVIS-style AI assistant for Android. Calls you "Boss", speaks with a
British voice, and shows an animated core that reacts when it listens, thinks and talks.

## What it does

- Chats using the Gemini API (streaming answers, optional Google Search)
- Voice input and spoken replies (English, Amharic input)
- Works offline for: time, date, battery, internet status, flashlight, volume,
  alarms, timers, opening apps and settings, simple calculator (`12 * 7`)
- Keeps your API key encrypted with the Android Keystore

## Get the APK (no computer needed)

1. Open the **Actions** tab, then **Build CYPHER APK**, then **Run workflow**
   (it also runs on every push to `main`).
2. When it turns green, open the **Releases** page and download `Cypher.apk`
   from the **CYPHER latest build** release.
3. Install it. Allow "install unknown apps" for your browser if asked.

## First run

1. Get a free Gemini API key at https://aistudio.google.com/apikey
2. Open CYPHER, tap the gear icon, paste the key, tap Save.
3. Type or tap the mic and talk.

## Try these

- `what time is it`
- `turn on the flashlight`
- `set an alarm for 6:30 am`
- `timer for 10 minutes`
- `open camera`
- `battery`
- anything else goes to Gemini

## Project layout

- `app/src/main/java/com/cypher/assistant/MainActivity.kt` UI, voice, chat flow
- `GeminiClient.kt` Gemini streaming client
- `PhoneController.kt` offline phone commands
- `CoreView.kt` animated core
- `Vault.kt` encrypted settings storage
- `Calculator.kt` and `CalculatorTest.kt` simple math and its tests

Requires Android 10 (API 29) or newer.
