# SANDAI Contact Android

Kotlin WebView app for the existing SANDAI digital namecard website. The website and backend stay on Render. This app loads:

`https://contact-web-8ny2.onrender.com`

When the user taps **Add To Contact**, the page calls `window.AndroidContactBridge.openAddContact(json)`. The app then opens the device's native Contacts editor with `Intent.ACTION_INSERT` and prefills name, organization, phone, and email. The user reviews the fields and saves.

The app does not write contacts itself, does not show a fake editor, and does not download VCF files.

The Contacts launcher is manufacturer-agnostic. It asks Android for the default Contacts INSERT handler first, then falls back to any installed Contacts app that can handle the standard insert intent. It does not assume Samsung, Xiaomi, OPPO, Vivo, Pixel, Huawei, or other Contacts apps behave identically.

## Trusted origins

Debug and release builds start on:

- `https://contact-web-8ny2.onrender.com`

Debug builds also trust these local origins if you pass `start_url`:

- `http://10.0.2.2:3001`
- `http://localhost:3001`
- `http://127.0.0.1:3001`

Release builds trust only the production HTTPS origin.

## Requirements

- Android 7.0 (API 24) or newer
- A device Contacts app that handles `android.intent.action.INSERT` for contacts
- Android Studio, or a JDK 17+ plus the Android SDK
- This machine currently has SDK platform `android-37.0` and build-tools `36.0.0`

HarmonyOS NEXT devices that cannot run Android APKs, or that do not expose an Android Contacts INSERT editor, are reported as unsupported.

## Build the debug APK

From this folder:

```bash
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
./gradlew assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## Install on an Android phone

These steps apply to Samsung, Xiaomi / Redmi, OPPO, Vivo, Google Pixel, Huawei EMUI, and other Android-compatible phones.

1. Copy `app-debug.apk` to the phone, or open it from Downloads after transferring it.
2. On the phone, allow installs from the app you used to open the APK if Android asks.
3. Install **SANDAI Contact**.
4. Open the app. It should load the production namecard site.
5. Open an employee card and tap **Add To Contact**.
6. Confirm the native Contacts editor opens with the employee fields filled in.
7. Review the fields, then tap Save in Contacts if they look correct.

If Contacts cannot open, the app shows a toast. It does not download a `.vcf` file.

Manufacturer Contacts apps can prefill fields differently. After the editor opens, check that name, organization, phone, and email are present before saving.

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
3. Confirm the native Contacts editor opens with name, organization, phone, and email filled in.
4. Review the fields and tap Save in Contacts.
5. Repeat on each manufacturer and Android version you need to support. Do not treat one successful phone as proof for every Contacts app.

Opening the same site in Chrome, Samsung Internet, Huawei Browser, or another mobile browser is a different path and is not this app. Production website code already detects `SANDAIContactApp/1.0` and calls the native bridge.

## Compatibility

Universal compatibility is not claimed. Contacts INSERT support must be confirmed on each manufacturer and Android version that matters for deployment. Record the device model, Android version, whether the editor opened, and which fields were prefilled.
