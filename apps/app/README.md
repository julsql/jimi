# JIMI App

JIMI is a chatbot-driven calendar assistant. The user chats in
natural language ("Add a meeting tomorrow at 2pm", "What's on my
schedule today?"), the backend extracts the structured event and
either acts on the connected calendar (Google, Microsoft, CalDAV) or
asks for missing fields. Creations are immediate; edits and deletions
are confirmed first.

This repo is the **client app**. One Expo / React Native codebase
runs on iOS, Android and Web. The Spring Boot backend lives in the
[`apps/api`](../api) directory of the same monorepo — see the
[monorepo README](../../README.md).

<p align="center">
  <img src="../../docs/screenshots/web-chat.png" alt="Chat screen (web)" width="80%">
</p>

The Android build is published on the Play Store:
<https://play.google.com/store/apps/details?id=fr.tsp.jimithechatbot>

## Table of contents

- [Features](#features)
- [Stack](#stack)
- [Prerequisites](#prerequisites)
- [Quickstart](#quickstart)
- [Project layout](#project-layout)
- [Routes](#routes)
- [Backend integration](#backend-integration)
- [Notable features](#notable-features)
- [Configuration](#configuration)
- [Tests](#tests)
- [Deployment](#deployment)
- [Store release](#store-release-automatic)
- [Android release build](#android-release-build)
- [License](#license)
- [Authors](#authors)

## Features

- Chat with your calendar: create, list, edit and delete events.
- Inline buttons to connect a calendar, confirm or cancel a change, and open an event.
- Google and Microsoft sign-in, or CalDAV credentials.
- Offline detection with retry.

## Stack

- **React Native 0.88** + **Expo SDK 58**
- **Expo Router** — file-based routing under `app/`
- **react-native-web** for the browser target
- **TypeScript strict**
- **AsyncStorage** for the persisted `userId` (so events stay
  associated with the same user across reloads)
- No icon library — small UI primitives are drawn from `View` /
  `Text` shapes

## Prerequisites

- Node.js 26 (the version used in CI) and npm
- A running API: see [`apps/api`](../api/README.md#quickstart)
- For native runs: Xcode and CocoaPods (iOS), Android Studio (Android)

## Quickstart

```bash
git clone git@github.com:julsql/jimi.git
cd jimi/apps/app
npm install

# Web (recommended for dev — fastest reload)
npm run web

# Native simulators
npm run ios        # Xcode required
npm run android    # Android Studio required

# Type-check
npm run typecheck

# Static web build → dist/
npm run build:web
```

The web dev server listens on <http://localhost:8081>. In development the app
talks to `http://localhost:8080` unless `EXPO_PUBLIC_API_URL` says otherwise.
Note that [`.env.example`](.env.example) points at the production API: if you
copy it to `.env`, change the URL for local work. To build against another API:

```bash
EXPO_PUBLIC_API_URL=https://jimi-api.julsql.fr npm run build:web
```

(See [`api/constants.ts`](api/constants.ts) for the resolution
order.)

## Project layout

```
.
├── app/                        # Expo Router routes (file-based)
│   ├── _layout.tsx             # Stack root + ApiHealthProvider + theme
│   ├── index.tsx               # → redirect to /home
│   ├── home.tsx                # Chat screen
│   ├── about.tsx               # About, calendar disconnection, data deletion
│   ├── connected.tsx           # OAuth return page
│   ├── privacy.tsx             # Privacy policy
│   ├── terms.tsx               # Terms of use
│   ├── support.tsx             # Support
│   └── error.tsx               # Error page
├── api/
│   ├── constants.ts            # baseUrl resolution (env var → fallback)
│   ├── apiServicePost.ts       # POST /chat and /chat/confirm clients
│   ├── calendarConnection.ts   # connect / disconnect calendars
│   ├── nativeCalendar.ts       # opens the device / web calendar
│   ├── installAuth.ts          # per-install secret (X-Jimi-Key)
│   ├── connectResult.ts        # reads the OAuth return URL
│   └── healthcheck.ts          # /chat probe used at startup
├── components/
│   ├── AppBar.tsx              # logo + status pill + nav buttons
│   ├── ChatBubble.tsx          # one message bubble (RichText for bot)
│   ├── RichText.tsx            # Markdown-lite renderer
│   ├── ChatActions.tsx         # connect / confirm / open event buttons
│   ├── ConnectCalendarSheet.tsx# calendar provider picker
│   ├── EmptyChat.tsx           # initial state w/ suggestions
│   ├── TypingIndicator.tsx     # 3-dot animation
│   └── OfflineBanner.tsx       # red banner when API is offline
├── contexts/
│   └── ApiHealthContext.tsx    # online/offline state + retry
├── hooks/
│   └── useUserId.ts            # AsyncStorage-backed persistent userId
├── models/
│   └── Message.ts              # MessageModel + ChatApiResponse parser
├── theme/
│   └── styles.ts               # colors, typography, spacing, shadow
├── assets/images/logo.png
├── app.json                    # Expo config (iOS/Android/Web)
├── Dockerfile                  # multi-stage: npm build → nginx
└── docker-compose.yml          # local dev runtime (one container)
```

## Routes

| Path         | Screen                               |
| ------------ | ------------------------------------ |
| `/`          | Redirects to `/home`                 |
| `/home`      | Chat with JIMI                       |
| `/about`     | About                                |
| `/connected` | Return page after a calendar sign-in |
| `/privacy`   | Privacy policy                       |
| `/terms`     | Terms of use                         |
| `/support`   | Support                              |
| `/error`     | Error page                           |

## Backend integration

Fully documented in [`apps/api/README.md`](../api/README.md). Every
user-scoped request carries the `X-Jimi-Key` header (`api/authHeaders.ts`).

### `POST /chat` — natural-language turn

```json
{ "userId": "u1", "message": "Add a meeting tomorrow at 2pm", "conversationId": null }
```

Response shape:

```json
{
  "conversationId": "<uuid|null>",
  "status": "AWAITING_INFO" | "AWAITING_CONFIRMATION" | "NEEDS_CONNECTION" | "COMPLETED" | "CANCELLED",
  "message": "...",
  "missingFields": []
}
```

The app keeps `conversationId` while `status === "AWAITING_INFO"`
and clears it on `COMPLETED`, so multi-turn extraction works
without any client-side state machine.

There is no in-app schedule page: the user's own calendar is the source
of truth.

## Notable features

### Persistent userId

`hooks/useUserId.ts` loads the `userId` from AsyncStorage on mount
(falls back to `localStorage` on web), generating + persisting a
fresh one if absent. Without persistence, the userId would
randomise on every reload and your events would appear lost.
Until storage resolves, `useUserId()` returns `null` and the chat
input is disabled.

### Healthcheck on startup

`api/healthcheck.ts` fires a probe `POST /chat` at app start to
verify the full chain (network → API → LLM). Status is exposed
through `ApiHealthContext` and drives:

- the AppBar pill (`Connecting…` / `Online` / `Offline`)
- the chat input (disabled when offline)
- a red `OfflineBanner` above the input with a "Retry" button
- `reportFailure()` flips the app to offline if a real `/chat`
  call fails or returns an empty body, and re-runs the probe in
  the background

### Markdown-lite rendering

Bot replies often contain Markdown: bold (`**...**`), italics
(`*...*`), bullet lists, line breaks. `components/RichText.tsx`
parses these into native `<Text>` and `<View>` elements — no
markdown library needed. User bubbles render as plain `<Text>`
(their content shouldn't be interpreted as Markdown).

### Anti-hallucination defenses

The extraction prompt has a strong "never invent" preamble, and schedule
answers are built only from the events read from the calendar — see
[`apps/api/.../global/Prompts.java`](../api/src/main/java/com/tsp/jimi_api/global/Prompts.java).

### SEO (web)

Titles, descriptions and canonical URLs live in [`seo/meta.ts`](seo/meta.ts); `build:web` writes
them into the exported HTML. A new public page goes there and in `public/sitemap.xml`
(`npm test` checks they match).

## Configuration

| Variable              | Purpose                            | Default                 |
| --------------------- | ---------------------------------- | ----------------------- |
| `EXPO_PUBLIC_API_URL` | Base URL of the JIMI API           | `http://localhost:8080` |
| `APP_PORT`            | Host port for the Docker container | `8101`                  |

`EXPO_PUBLIC_API_URL` is baked into the JS bundle at build time —
it can't be changed at runtime without rebuilding.

When testing on **emulator/native**, `localhost` won't reach your
host machine. Use:

- Android emulator → `http://10.0.2.2:8080`
- iOS simulator → `http://localhost:8080` (works as-is)
- Physical device on Wi-Fi → your Mac's LAN IP

## Tests

```bash
npm run typecheck
npm test            # unit tests (node --test)
```

End-to-end tests of the web app (Playwright) run from the repository root with
`make test-e2e`: see the [monorepo README](../../README.md#tests).

## Deployment

Deployment is fully automated through the container registry — no
SSH, no host checkout, no per-host nginx.

1. **CI build & push.** [`.github/workflows/app.yml`](../../.github/workflows/app.yml)
   (monorepo root) runs on every push to `main` touching `apps/app/` (and on manual dispatch): it builds the multi-stage
   Dockerfile (`npm ci` + `npm run build:web`, served by an internal
   nginx) with `EXPO_PUBLIC_API_URL` baked in as a build arg, then
   pushes the image to **GHCR** (`ghcr.io/julsql/jimi/app`), tagged
   `latest` and `sha-<commit>`.
2. **k3s auto-rollout via Keel.** Deployment is automatic: after the
   push, the CI pings the server (Keel webhook), which updates its
   pods. No manual `kubectl` step is needed to ship a merged change.

The Kubernetes manifests (Deployment, Service, Ingress + TLS) live in
the server repo (`k3s/jimi/`), not here.

## Store release (automatic)

Merging the release-please PR creates the `app-vX.Y.Z` GitHub release, then
[`store-release.yml`](../../.github/workflows/store-release.yml):

- **Android** — EAS build, submitted to the Play Store _production_ track;
- **iOS** — EAS build, uploaded to App Store Connect, then submitted for review
  by fastlane (released automatically once approved).

`versionCode` / `CFBundleVersion` are managed and incremented by EAS. To replay a
release: _Actions → store-release → Run workflow_ with the tag.

One-time setup:

1. GitHub secrets: `EXPO_TOKEN`, `ASC_KEY_ID`, `ASC_ISSUER_ID`, `ASC_KEY_P8`
   (content of the `.p8` file).
2. `eas credentials`: assign a Google Play service account key (Android) and an
   App Store Connect API key (iOS submit) to the project.
3. `eas build:version:set` for both platforms, with a value at least equal to the
   last build number uploaded to the store.
4. Optional: add required reviewers to the `stores` GitHub environment to approve
   each publication.

The release notes and listing languages live in
[`fastlane/Fastfile`](./fastlane/Fastfile).

## Android release build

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
by hand — `versionCode` in both [`app.json`](./app.json) and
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

## License

MIT — see [LICENSE](./LICENSE).

## Authors

- Jul SQL
