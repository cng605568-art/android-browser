# Kestrel

A fast, open-source, desktop-class Android browser built on Mozilla **GeckoView**. It has uBlock Origin built in, installs any Firefox add-on, has a desktop mode that sites can't detect as a phone, shows a PC-style tab strip on tablets and Samsung DeX, and puts a one-handed address bar at the bottom of phones. It has no analytics, ads or accounts, and every APK is built for free by GitHub Actions.

> **Status:** v1.0 feature set complete, plus history, find in page, private tabs, a password manager, site notifications and reader view. Grab an APK from the latest green Actions run (see [Download](#download)).

## Features

**uBlock Origin, built in.** Every build downloads the latest release from [Raymond Hill's official GitHub releases](https://github.com/gorhill/uBlock/releases), verifies it, and bundles it unmodified. It installs on first launch and appears in Add-ons like any other add-on, with its dashboard, element picker and custom filter lists.

**Full Firefox add-ons.** You can install add-ons from [addons.mozilla.org](https://addons.mozilla.org), pick a local `.xpi` file, or open one from a file manager. Add-on popups (uBlock Origin, Bitwarden, Dark Reader, Tampermonkey) open in a resizable panel. `about:config` is one tap away, behind a warning.

**Real desktop mode**, for all sites or per site. It sends a desktop user agent (`USER_AGENT_MODE_DESKTOP`) and lays the page out on a desktop-width viewport (`VIEWPORT_MODE_DESKTOP`, GeckoView's equivalent of WebView's wide-viewport/overview mode). Google Docs, Notion, Figma and GitHub then serve their full desktop interfaces.

**Your choice of search engine.** Startpage, DuckDuckGo, Brave Search and Google are built in. You can also add any URL template with `%s`, such as your own SearXNG instance, or an OpenSearch engine.

**Layout that fits the screen:**

| Screen | Layout |
| --- | --- |
| Tablet, foldable, Samsung DeX, desktop window | Top tab strip with favicons, close buttons, `+` and pinned tabs; compact address bar |
| Phone | Address bar at the bottom: swipe it left/right to switch tabs, swipe up for the tab grid |

**Hardware keyboard shortcuts:**

| Keys | Action |
| --- | --- |
| `Ctrl+T` | New tab |
| `Ctrl+W` | Close tab |
| `Ctrl+Shift+T` | Reopen closed tab |
| `Ctrl+Tab` / `Ctrl+Shift+Tab` | Next / previous tab |
| `Ctrl+L` | Focus address bar |
| `Ctrl+R` / `F5` | Reload |
| `Alt+Left` / `Alt+Right` | Back / forward |
| `Ctrl+Shift+P` | New private tab |
| `Ctrl+F` | Find in page |
| `F3` / `Shift+F3` (or `Ctrl+G` / `Ctrl+Shift+G`) | Next / previous match |
| `Ctrl+H` | History |
| `Ctrl+Alt+R` | Reader view |

**History and find in page.** Pages you visit in normal tabs go into a local history database. Search it, delete single pages or clear the last hour, today, the last 7 days or everything. The address bar suggests pages you visit often or recently. Find in page highlights every match and shows "3 of 12".

**Private tabs.** Private tabs are a separate set of tabs (the mask button on the tab strip, the Private section of the phone's tab overview, or `Ctrl+Shift+P`). They are never saved, never go into history, and Gecko discards their cookies, cache and site storage when you close the last one. Add-ons only run in private tabs when you allow them in Add-ons; uBlock Origin is allowed by default.

**Password manager.** Kestrel offers to save or update a password after you sign in, and fills it in next time. Saved passwords are encrypted with AES-256-GCM. The key is created inside Android's Keystore (in the phone's secure hardware where it has some) and can't be read out, so the encrypted file is useless if it is copied off the phone. The Passwords screen asks for your fingerprint, face or screen lock first and locks again when you leave the browser. Passwords are never synced or uploaded, and they're excluded from Android backup and from phone-to-phone transfer. You can import a CSV export from Chrome, Firefox, Edge or Bitwarden. There is deliberately no plain-text export.

**Site notifications.** Sites can ask to send notifications; allowed ones appear as normal Android notifications, and tapping one takes you back to the site. They work while Kestrel is open or running in the background. Push notifications for sites you've closed (Web Push) would need Google's Firebase service, which Kestrel doesn't include. Settings > Site permissions lists every allow or block decision and lets you reset it.

**Reader view.** On articles, a book icon appears in the address bar. Reader view removes menus, ads and clutter, and lets you change the text size, font (sans or serif) and colours (light, sepia, dark or automatic). It uses Mozilla's [Readability](https://github.com/mozilla/readability) library, the same one Firefox uses, inside a small built-in extension. Everything runs on the device; the article is never sent anywhere.

**Your data stays on your device.** Bookmarks and settings export to a JSON file, and bookmarks also export to the standard HTML format that Firefox and Chrome import. Both go through Android's file picker. Google cloud backup of app data is switched off. On Android 12+, phone-to-phone transfer when you set up a new device still copies everything except saved passwords.

**Also built in:** tabs that survive restarts, Ctrl+Shift+T-style undo for closed tabs, pinned tabs, long-press menus for links and images, a copy/paste toolbar for selected text, downloads that keep going in the background, native pickers for page dialogs (dates, colours, `<select>` lists, file and camera uploads), site permission prompts, HTTPS-only mode, Total Cookie Protection and Global Privacy Control.

**Not included:** sync between devices, push notifications for closed sites (Web Push), and uploading whole folders.

**Design rules:** dense and utility-first, with 6–8 dp corners, 1 dp hairline dividers and a true-black (`#000000`) OLED dark theme. There are no gradients, glass effects or oversized cards. Every control has a 48 dp touch target and ripple feedback.

## Download

1. Open the repository's **Actions** tab and click the latest green **Build APK** run.
2. Under **Artifacts**, download the APK for your device (you need to be signed in to GitHub):

   | File | Use it for |
   | --- | --- |
   | `…-arm64-v8a-…apk` | Almost every phone and tablet from the last 8 years, Samsung DeX |
   | `…-other-ABIs-…` | `armeabi-v7a` for old 32-bit phones, `x86_64` for Chromebooks and emulators |

3. Prefer `release` over `debug` when both exist. It is optimised and noticeably smoother. Release APKs are built only when the signing secrets below are set.

Artifacts are kept for 30 days. You need Android 8.0 or newer.

## Signed builds that update in place

Without a permanent key, each CI build is signed with a throwaway key. Android then refuses to install a new build over the old one, and you must uninstall first, which deletes your tabs and bookmarks. Adding a key once fixes this for every future build. It also turns on optimised release APKs.

1. **Make a keystore**, or reuse one you already have. Keep it and its password safe: if you lose them, you can never update the installed app again.

   ```sh
   keytool -genkeypair -v -keystore kestrel-release.jks -alias kestrel -keyalg RSA -keysize 4096 -validity 10000
   ```

   `keytool` comes with any JDK, including the one inside Android Studio.

2. **Turn it into text**:

   ```powershell
   # Windows PowerShell: copies the text to the clipboard
   [Convert]::ToBase64String([IO.File]::ReadAllBytes("kestrel-release.jks")) | Set-Clipboard
   ```

   ```sh
   # Linux
   base64 -w0 kestrel-release.jks
   # macOS
   base64 -i kestrel-release.jks
   ```

3. **Add repository secrets** under **Settings → Secrets and variables → Actions → New repository secret**:

   | Secret | Required | Value |
   | --- | --- | --- |
   | `ANDROID_KEYSTORE_BASE64` | yes | The text from step 2 |
   | `ANDROID_KEYSTORE_PASSWORD` | yes | Keystore password |
   | `ANDROID_KEY_ALIAS` | no | Key alias; the keystore's first key is used if unset |
   | `ANDROID_KEY_PASSWORD` | no | Key password, if it differs from the keystore password |

4. Start a build with **Actions → Build APK → Run workflow**.

With the key in place, both debug and release APKs are signed with it, so either can update the other.

## Build locally

You need JDK 21 and the Android SDK with platform 37. Android Studio installs both.

1. **Bundle uBlock Origin.** Download the latest `uBlock0_<version>.firefox.signed.xpi` from [the releases page](https://github.com/gorhill/uBlock/releases/latest). It is a zip file: extract it into `app/src/main/assets/extensions/ublock_origin/` so that `manifest.json` sits directly in that folder. The build stops with an explanation if this step is skipped. With `curl`, `jq` and `unzip`:

   ```sh
   url="$(curl -s https://api.github.com/repos/gorhill/uBlock/releases/latest \
     | jq -r '.assets[] | select(.name | endswith(".firefox.signed.xpi")) | .browser_download_url')"
   curl -L -o /tmp/ublock.xpi "$url"
   rm -rf app/src/main/assets/extensions/ublock_origin
   unzip -q /tmp/ublock.xpi -d app/src/main/assets/extensions/ublock_origin
   ```

2. **Build**: run `./gradlew assembleDebug` (Windows: `gradlew.bat assembleDebug`). The APKs appear in `app/build/outputs/apk/debug/`.

3. **Signed release** (optional): set `ANDROID_KEYSTORE_PATH`, `ANDROID_KEYSTORE_PASSWORD` and `ANDROID_KEY_ALIAS` (plus `ANDROID_KEY_PASSWORD` if it differs), then run `./gradlew assembleRelease`.

## How the CI pipeline works

`.github/workflows/build-apk.yml` runs on every push to `main`, on pull requests and on demand, on GitHub's free `ubuntu-latest` runners:

1. Validates the Gradle wrapper against Gradle's published checksums.
2. Sets up JDK 21 and restores the Gradle cache.
3. Fetches uBlock Origin through the GitHub Releases API, preferring the Mozilla-signed Firefox package. It then checks the file against GitHub's SHA-256 digest, tests the archive, unpacks it into `app/src/main/assets/extensions/ublock_origin/`, and verifies that `manifest.json` has the add-on ID `uBlock0@raymondhill.net`, a valid manifest version, a version number and its default locale files.
4. Decodes the signing key, if the secrets are set.
5. Compiles every regular expression in the app with ICU, the regex engine Android uses (`.github/scripts/check-regex-icu.py`). Desktop Java accepts some patterns that Android rejects at runtime, so JVM tools can't catch these. It also checks that every component the manifest declares has a source file (`.github/scripts/check-manifest-classes.sh`).
6. Runs `./gradlew assembleDebug`, plus `./gradlew assembleRelease` when a key is present.
7. Checks that every APK contains Gecko's native library for its CPU type and the uBlock Origin files, then renames the APKs `Kestrel-<version>-build<run>-<abi>-<type>.apk`.
8. Uploads the arm64 APK as a direct download and the other CPU types as a zip, and writes a summary with uBlock Origin, GeckoView and APK sizes on the run page.
9. Boots an Android 15 emulator (Pixel 6 screen), installs the x86_64 APK and walks through the browser (`.github/scripts/launch-smoke-test.sh`): an article, reader view, find in page, history, signing in on a test page and saving the password, a site notification, the Passwords screen and a private tab. It checks that the saved-passwords file is encrypted and that Android really shows the notification. The run fails if the app crashes or a check fails, and the log shows crash stack traces, the browser's own log and a screenshot of each step. The APKs are uploaded before this step, so it doesn't delay downloads.

Dependabot (`.github/dependabot.yml`) opens a pull request each week when GeckoView or another dependency has a new release. Each pull request is built before you merge it. GeckoView follows Firefox's release schedule, so these updates carry its security fixes.

## Project structure

```
android-browser/
├── .github/
│   ├── dependabot.yml                  Weekly dependency and action updates
│   ├── workflows/build-apk.yml         Free APK build pipeline
│   ├── scripts/                        Build checks and the emulator walkthrough
│   └── smoke-site/                     Sign-in and notification test pages for the walkthrough
├── app/
│   ├── build.gradle.kts                App module: SDK levels, signing, ABI splits, dependencies
│   ├── proguard-rules.pro              R8 rules for release builds
│   └── src/main/
│       ├── AndroidManifest.xml         Browser intents, DeX/desktop windowing, downloads
│       ├── assets/extensions/
│       │   ├── ublock_origin/          Filled by CI (git-ignored)
│       │   └── reader/                 Built-in reader view extension (Mozilla Readability)
│       ├── java/io/github/cng605568art/browser/
│       │   ├── BrowserApplication.kt   Starts GeckoView (main process only)
│       │   ├── AppContainer.kt         Wires everything together; engine settings
│       │   ├── MainActivity.kt         Links from other apps, keyboard shortcuts, fullscreen
│       │   ├── tabs/                   TabRepository (restore, undo close, private tabs), page events, error pages
│       │   ├── history/                HistoryRepository (SQLite), GeckoView history delegate
│       │   ├── passwords/              Encrypted login store, Keystore cipher, CSV import, device unlock
│       │   ├── notifications/          Site notifications as Android notifications
│       │   ├── reader/                 Reader view (talks to the reader extension)
│       │   ├── extensions/             ExtensionManager (built-in uBlock Origin), ExtensionPopupHost
│       │   ├── desktop/                DesktopModeManager
│       │   ├── search/                 SearchEngineManager (URL templates, OpenSearch)
│       │   ├── backup/                 BackupManager (JSON backup, bookmarks.html)
│       │   ├── input/                  KeyboardShortcutHandler
│       │   ├── downloads/              Download controller and foreground service
│       │   ├── prompts/, permissions/  Page dialogs and site permissions
│       │   ├── bookmarks/, settings/, core/
│       │   └── ui/                     Compose UI: phone and desktop layouts, tab switcher, screens, theme
│       └── res/                        Theme, launcher icon, backup rules, file-provider paths
├── gradle/
│   ├── libs.versions.toml              Every dependency version in one place
│   └── wrapper/                        Gradle wrapper (Gradle 9.9.4)
├── build.gradle.kts                    Root build: plugin versions
├── settings.gradle.kts                 Repositories (Google, Maven Central, maven.mozilla.org)
└── gradle.properties                   Build performance settings
```

## Tech stack

| Component | Version |
| --- | --- |
| GeckoView (stable channel, Firefox 162) | 162.0.20261204170453 |
| Android Gradle Plugin | 9.5.3 |
| Gradle | 9.9.4 |
| Kotlin | 2.5.0 |
| Jetpack Compose / Material 3 | 1.13.1 / 1.5.0 |
| kotlinx.serialization / coroutines | 1.13.0 / 1.11.0 |
| Android | min 8.0 (API 26), target API 36, compile API 37 |

The app targets API 36 rather than 37 on purpose. Apps targeting Android 17 are blocked from the local network until the user grants a new runtime permission, which would break router admin pages, NAS dashboards and `localhost` development servers in a browser.

The app adds no analytics, crash reporting or ad SDKs. The table above is its complete list of libraries, plus Mozilla's Readability JavaScript library inside the reader view extension. History uses Android's built-in SQLite and passwords use Android's built-in Keystore and biometric prompt, so neither needs a library.

If the browser crashes, it saves the error details in its private storage and offers them on the next launch with **Copy** and **Share** buttons. If it can't start at all, it shows the details instead of closing. Nothing is sent anywhere unless you send it yourself.

## Verify an APK

A browser sees everything you type, including passwords, so you shouldn't have to take its word for it. Every APK is built in public by GitHub Actions from the code in this repository, and you can check that in two independent ways:

1. **Build provenance.** Each APK built from `main` gets a signed attestation from GitHub. It records the exact commit and workflow run that produced the APK. To check a downloaded APK with the [GitHub CLI](https://cli.github.com/):

   ```sh
   gh attestation verify Kestrel-1.0.0-build12-arm64-v8a-release.apk --repo cng605568-art/android-browser
   ```

2. **Signing certificate.** Each run summary shows the SHA-256 fingerprint of the certificate that signed its APKs. The official fingerprint is the one shown on runs from this repository's `main` branch. An APK signed with any other certificate did not come from this project. Check a file with `apksigner verify --print-certs <file>.apk` from the Android SDK, or with an on-device app such as App Manager. Once Kestrel is installed, Android itself refuses any update signed with a different certificate.

## Licence

Kestrel is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version. See [LICENSE](LICENSE). Anyone who distributes a modified version must publish its source code under the same terms.

Third-party software:

- **GeckoView** © Mozilla, [MPL 2.0](https://www.mozilla.org/MPL/2.0/).
- **uBlock Origin** © Raymond Hill and contributors, [GPLv3](https://github.com/gorhill/uBlock/blob/master/LICENSE.txt). It is bundled unmodified from the official releases; its source code is at [github.com/gorhill/uBlock](https://github.com/gorhill/uBlock).
- **Readability** 0.6.0 © Arc90 Inc and Mozilla, [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0). Bundled unmodified in `app/src/main/assets/extensions/reader/readability/`, from the official npm package `@mozilla/readability`.
