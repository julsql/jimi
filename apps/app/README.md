# JIMI app

Expo / React Native client of [JIMI](../../README.md) for iOS, Android and the web: chat with your
calendar.

> [Web](https://jimi.julsql.fr) ·
> [Play Store](https://play.google.com/store/apps/details?id=fr.tsp.jimithechatbot)

<p align="center">
  <img src="../../docs/screenshots/web-chat.png" alt="Chat screen (web)" width="80%">
</p>

## Features

- Create, list, edit and delete events by chat
- Buttons to connect a calendar, confirm or cancel a change, open an event
- Offline detection with retry

How identity, health check and rendering work: [docs/behaviour.md](docs/behaviour.md).

## Getting started

### Prerequisites

Node.js 26 and a running [API](../api/README.md#run). For native runs: Xcode and CocoaPods, or Android
Studio.

### Installation

```sh
cd apps/app
npm install
```

### Run

```sh
npm run web         # http://localhost:8081
npm run ios
npm run android
npm run build:web   # static build in dist/
```

## Configuration

| Variable | Default | Role |
| --- | --- | --- |
| `EXPO_PUBLIC_API_URL` | `http://localhost:8080` (development) | API URL, baked in at build time |
| `APP_PORT` | `8101` | Host port of the Docker container |

[`.env.example`](.env.example) points at the production API. Android emulator: use
`http://10.0.2.2:8080`; physical device: your computer's LAN IP.

## Tests

```sh
npm run typecheck
npm test
```

A new public page goes in `seo/meta.ts` and `public/sitemap.xml` (`npm test` checks they match).
End-to-end: [`e2e`](../../e2e/README.md).

## Deployment

**Web:** a push to `main` touching `apps/app/` publishes the image and redeploys production.

**Stores:** merging the release-please PR builds with EAS and submits to the Play Store and App Store
(replay: *Actions → store-release*). One-time setup: secrets `EXPO_TOKEN`, `ASC_KEY_ID`,
`ASC_ISSUER_ID`, `ASC_KEY_P8`, `eas credentials` and `eas build:version:set`. Listing texts are in
`fastlane/Fastfile`.

**Manual Android build (fallback):** raise `versionCode` in `app.json` and `android/app/build.gradle`
(above the one held by EAS, then update EAS), run
`EXPO_PUBLIC_API_URL=https://jimi-api.julsql.fr npx expo prebuild --platform android`, then
`./gradlew bundleRelease` in `android/`.

- **Always reuse the same upload keystore** (`android/app/jimi-release.keystore`, never committed, back
  it up); credentials are the `JIMI_UPLOAD_STORE_FILE`, `_KEY_ALIAS`, `_STORE_PASSWORD` and
  `_KEY_PASSWORD` properties in `~/.gradle/gradle.properties`.
- **`prebuild` wipes the release `signingConfigs`**: restore it, or the bundle is signed with the debug
  key (check with `jarsigner -verify -verbose -certs`).
- `EXPO_PUBLIC_API_URL` must also be visible during `bundleRelease` (`.env` or command prefix).

Full procedures: [store release](docs/store-release.md), [manual Android build](docs/android-release.md).

## License

[MIT](LICENSE).
