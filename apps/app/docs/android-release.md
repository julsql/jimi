# Android release build (manual)

End-to-end procedure for shipping a new version of the Android app
to the Play Store (`fr.tsp.jimithechatbot`). The Play Store
listing is bound to the existing upload signing key — **always
reuse the same keystore**; rotating it would force republishing as
a brand-new app and lose the install base.

### Prerequisites

Once per machine:

- **Android SDK** installed (Android Studio is the easiest way).
  Either export `ANDROID_HOME=$HOME/Library/Android/sdk` in your
  shell, or create `android/local.properties` with
  `sdk.dir=/Users/<you>/Library/Android/sdk`.
- **JDK 17** (bundled with recent Android Studio).
- **Keystore file** copied to `android/app/jimi-release.keystore`
  (gitignored via `android/app/*.keystore` — never commit it).
- **Signing credentials** in `~/.gradle/gradle.properties`
  (Gradle's user-level file, read automatically on every build,
  outside any repo):

  ```properties
  # ~/.gradle/gradle.properties
  JIMI_UPLOAD_STORE_FILE=jimi-release.keystore
  JIMI_UPLOAD_KEY_ALIAS=<alias>
  JIMI_UPLOAD_STORE_PASSWORD=<keystore password>
  JIMI_UPLOAD_KEY_PASSWORD=<key password>
  ```

  `android/app/build.gradle` reads them via `signingConfigs.release`.
  If any of the four is missing, `bundleRelease` errors out with
  _"Keystore file not set for signing config release"_.

> ⚠️ Losing the keystore means losing the ability to publish
> updates ever again. Back it up outside this machine (password
> manager, encrypted vault, etc.).

### Manual release procedure (fallback)

The build number must be above the one EAS holds (`eas build:version:get`), and
EAS must then be updated with `eas build:version:set`.

**1. Bump the version**

The semver (`version` / `versionName`) comes from **release-please**:
merge its release PR first (see step 6). Then bump the build number
by hand — `versionCode` in both [`app.json`](../app.json) and
`android/app/build.gradle` (the committed native project wins over
`app.json`).

`versionCode` must be a strictly increasing integer — Play Console
rejects equal or lower values. Check the current live code in Play
Console → _Production_ → latest release.

**2. Sync the native project**

```bash
EXPO_PUBLIC_API_URL=https://jimi-api.julsql.fr \
  npx expo prebuild --platform android
```

This propagates `app.json` (icon, version, package) into the
`android/` Gradle project and bakes the prod API URL into the JS
bundle. Re-run it whenever `app.json` or `assets/images/logo.png`
changes.

> ⚠️ **`prebuild` regenerates `android/app/build.gradle` from
> scratch and wipes the release `signingConfigs` block.** After
> running it, you must re-inject the upload-key signing config
> before building. In `android/app/build.gradle`, find:
>
> ```gradle
> signingConfigs {
>     debug { ... }
> }
> buildTypes {
>     ...
>     release {
>         // Caution! In production, you need to generate your own keystore file.
>         signingConfig signingConfigs.debug
>         ...
>     }
> }
> ```
>
> and replace it with:
>
> ```gradle
> signingConfigs {
>     debug { ... }
>     release {
>         if (project.hasProperty('JIMI_UPLOAD_STORE_FILE')) {
>             storeFile file(JIMI_UPLOAD_STORE_FILE)
>             storePassword JIMI_UPLOAD_STORE_PASSWORD
>             keyAlias JIMI_UPLOAD_KEY_ALIAS
>             keyPassword JIMI_UPLOAD_KEY_PASSWORD
>         }
>     }
> }
> buildTypes {
>     ...
>     release {
>         signingConfig signingConfigs.release    // ← swap .debug → .release
>         ...
>     }
> }
> ```
>
> Skipping this step produces an AAB signed with the **debug
> keystore** — Play Console will reject it (or worse, accept it
> and break update compatibility for existing users). Always
> verify with `jarsigner -verify -verbose -certs <aab>` before
> uploading.

**3. Build the signed AAB**

```bash
cd android
./gradlew bundleRelease
```

Output: `android/app/build/outputs/bundle/release/app-release.aab`
(typically 30–50 MB, ~3–5 min on a recent Mac). Gradle automatically
signs it using the credentials from `~/.gradle/gradle.properties`.

> ⚠️ **`EXPO_PUBLIC_API_URL` must be visible to Metro at bundle
> time, not just at prebuild time.** It's inlined into the JS
> bundle by the `:app:createBundleReleaseJsAndAssets` task that
> runs _inside_ `bundleRelease`. The repo's `.env` file
> (gitignored, copied from `.env.example`) makes Metro pick it up
> automatically. On a fresh clone or CI, either:
>
> - copy `.env.example` to `.env` before building, **or**
> - prefix the build command: `EXPO_PUBLIC_API_URL=https://jimi-api.julsql.fr ./gradlew bundleRelease`
>
> A release build without it refuses to start (the
> `http://localhost:8080` fallback is for development only).
> Verify after building:
>
> ```bash
> unzip -p android/app/build/outputs/bundle/release/app-release.aab \
>   base/assets/index.android.bundle | strings | \
>   grep -ao 'jimi-api\.julsql\.fr'
> ```
>
> Must return at least one match. (Use `\.` to escape the dots and
> `-ao` to extract the literal substring — the Hermes string table
> concatenates everything onto one line, so a plain `grep` will
> either match silently or appear to find nothing.) For
> completeness, also confirm the fallback got tree-shaken:
>
> ```bash
> unzip -p android/app/build/outputs/bundle/release/app-release.aab \
>   base/assets/index.android.bundle | strings | \
>   grep -c "localhost:8080"
> ```
>
> Must return `0`. A non-zero count means R8 didn't dead-code
> eliminate the fallback branch — the env var was missing.

**4. Smoke-test the build (optional but recommended)**

The AAB itself can't be installed directly — it's a Play Store
distribution format. Two ways to verify:

- **APK fallback** for local testing — `./gradlew assembleRelease`
  produces a signed APK at
  `android/app/build/outputs/apk/release/app-release.apk`.
  Install it on a device/emulator with
  `adb install -r app-release.apk`.
- **Internal testing track** on Play Console — upload the AAB,
  add yourself as a tester, install via the opt-in URL. This is
  the closest to what real users will receive.

**5. Upload to Play Console**

[Play Console](https://play.google.com/console) → JIMI →
_Production_ (or _Internal testing_ / _Closed testing_ for staged
rollouts) → _Create new release_ → upload the `.aab` → fill in
the release notes → _Review release_ → _Start rollout_.

For risk-averse releases, start the rollout at 10–20% and ramp up
over a few days while watching the _Crashes & ANRs_ dashboard.

**6. Tag the release in git**

Versions and tags are handled by **release-please** at the monorepo
root: merging its release PR bumps `package.json`, `app.json`,
`android/app/build.gradle` and `ios/.../Info.plist`, writes
`CHANGELOG.md` and tags `app-vX.Y.Z`. Only `versionCode` (step 1)
stays manual. Build the AAB from that tag so it can be rebuilt
exactly if the Play Store ever asks for a re-upload.

### Troubleshooting

| Symptom                                                         | Cause                                                        | Fix                                                                             |
| --------------------------------------------------------------- | ------------------------------------------------------------ | ------------------------------------------------------------------------------- |
| `SDK location not found`                                        | `ANDROID_HOME` not set and no `android/local.properties`     | Export `ANDROID_HOME` or create `local.properties` (see _Prerequisites_).       |
| `Keystore file not set for signing config release`              | `~/.gradle/gradle.properties` missing or incomplete          | Re-create it with all four `JIMI_UPLOAD_*` properties.                          |
| `Version code X has already been used`                          | `versionCode` in `app.json` is not above the last live one   | Bump `android.versionCode` and rerun `prebuild` + `bundleRelease`.              |
| Play Console: _"Your APK or Android App Bundle is not signed…"_ | A previous build wasn't signed (e.g. a `JIMI_UPLOAD_*` typo) | Verify with `jarsigner -verify -verbose app-release.aab` then rebuild.          |
| App installs but immediately crashes / blank screen             | API URL not baked at build time                              | Always pass `EXPO_PUBLIC_API_URL=...` on the `prebuild` line, not on `gradlew`. |
