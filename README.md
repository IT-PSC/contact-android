# SANDAI Contact Android

Lightweight Android WebView wrapper for the existing SANDAI digital namecard website. The site stays in `contact-web`. This app loads that site and opens the native Contacts **Add contact** screen when the user taps **Add To Contact**.

## What it does

1. Loads the digital namecard site in a WebView.
2. Exposes `window.AndroidContactBridge.openAddContact(json)` only on trusted origins.
3. Receives name, phone, email, company, title, and notes from the existing Add To Contact button.
4. Starts `Intent.ACTION_INSERT` so Android Contacts can prefill those fields.
5. Lets the user tap Save in the native Contacts app.

The app does not write contacts itself and does not show a fake editor.

## Trusted origins

Debug builds trust:

- `https://contact-web-8ny2.onrender.com`
- `http://10.0.2.2:3001` (emulator → host machine)
- `http://localhost:3001`
- `http://127.0.0.1:3001`

Release builds trust only `https://contact-web-8ny2.onrender.com`.

## Requirements

- Android Studio, or a JDK 17+ plus the Android SDK
- This machine currently has SDK platform `android-37.0` and build-tools `36.0.0`
- Website running locally, or the deployed site after the bridge-aware web changes are published

## Build

From this folder:

```bash
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
./gradlew assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## Run on the emulator with the local website

1. Start the backend and website:

```bash
cd ../contact-backend && npm run dev
cd ../contact-web && npm run dev
```

2. Start an emulator, then:

```bash
./gradlew installDebug
adb shell am start -n com.sandai.contact/.MainActivity
```

The debug build opens `http://10.0.2.2:3001/`.

## Run on a real phone with the local website

```bash
adb reverse tcp:3001 tcp:3001
adb reverse tcp:4000 tcp:4000
./gradlew installDebug
adb shell am start -n com.sandai.contact/.MainActivity --es start_url "http://127.0.0.1:3001/card/bobby-tandy/digital"
```

`adb reverse` is required so the phone can reach the computer's localhost servers.

## Run against production

Install a release build, or change the debug `START_URL`. Production testing needs the website deploy that includes the `AndroidContactBridge` client code.

## Test Add To Contact

1. Open an employee card in this app.
2. Tap **Add To Contact**.
3. Confirm the native Contacts editor opens with name, phone, email, and company filled in.
4. Tap Save in Contacts.

If Contacts is missing, the app shows a toast and does not download a VCF file.
