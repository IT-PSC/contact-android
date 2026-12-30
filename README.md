# SANDAI Contact Android

Lightweight Android WebView wrapper for the existing SANDAI digital namecard website. The website and backend stay on Render. This app loads:

`https://contact-web-8ny2.onrender.com`

When the user taps **Add To Contact**, the page calls `window.AndroidContactBridge.openAddContact(json)`. The app then opens the native Contacts editor with `Intent.ACTION_INSERT` and prefills name, phone, email, company, title, and notes.

The app does not write contacts itself, does not show a fake editor, and does not download VCF files.

## Trusted origins

Debug and release builds start on:

- `https://contact-web-8ny2.onrender.com`

Debug builds also trust these local origins if you pass `start_url`:

- `http://10.0.2.2:3001`
- `http://localhost:3001`
- `http://127.0.0.1:3001`

Release builds trust only the production HTTPS origin.

## Requirements

- Android Studio, or a JDK 17+ plus the Android SDK
- This machine currently has SDK platform `android-37.0` and build-tools `36.0.0`

## Build the debug APK

From this folder:

```bash
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
./gradlew assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## Install on a Huawei phone

1. Copy `app-debug.apk` to the phone, or open it from Downloads after transferring it.
2. On the phone, allow installs from the app you used to open the APK if Android asks.
3. Install **SANDAI Contact**.
4. Open the app. It should load the production namecard site.
5. Open an employee card and tap **Add To Contact**.
6. Confirm the native Contacts editor opens with the employee fields filled in.
7. Tap Save in Contacts if the fields look correct.

If Contacts cannot open, the app shows a toast. It does not download a `.vcf` file.

## Optional local website testing

Start the local site, then launch the debug app with a trusted local URL:

```bash
adb reverse tcp:3001 tcp:3001
adb reverse tcp:4000 tcp:4000
./gradlew installDebug
adb shell am start -n com.sandai.contact/.MainActivity --es start_url "http://127.0.0.1:3001/card/bobby-tandy/digital"
```

## Test Add To Contact

1. Open an employee card in this app.
2. Tap **Add To Contact**.
3. Confirm the native Contacts editor opens with name, phone, email, and company filled in.
4. Tap Save in Contacts.

Production website code already detects `SANDAIContactApp/1.0` and calls the native bridge. Opening the same site in Huawei Browser or Chrome is a different path and is not this app.
