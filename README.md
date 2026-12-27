<p align="center"><img src="docs/jimi.png" alt="JIMI" width="120"></p>

# JIMI

A conversational calendar assistant. You write "Add a meeting tomorrow at 2pm" or "What's on my
schedule today?", an LLM extracts the intent and the structured event, and the API acts on your
calendar — or asks for what is missing.

JIMI works on the user's **real** calendar (Google, Microsoft, CalDAV: iCloud, Fastmail,
Nextcloud…). The LLM never performs a destructive action: an edit or a deletion waits for an
explicit confirmation, then is applied without going back to the LLM. A creation is written
immediately, without confirmation.

- Web: [jimi.julsql.fr](https://jimi.julsql.fr)
- Android: [Play Store](https://play.google.com/store/apps/details?id=fr.tsp.jimithechatbot)
- API: [jimi-api.julsql.fr](https://jimi-api.julsql.fr/swagger-ui/index.html)

## Preview

<p align="center">
  <img src="docs/screenshots/web-chat.png" alt="Chat screen (web)" width="80%">
</p>

<p align="center">
  <img src="docs/screenshots/iphone-chat.png" alt="Chat on iPhone: adding a meeting" width="30%">
  <img src="docs/screenshots/android-chat.png" alt="Chat on Android: adding a meeting" width="30%">
</p>

## Features

- Create, list, edit and delete events in natural language, in the language of your message.
- Missing information is asked for, never invented.
- Edits and deletions are shown in full and applied only after you confirm.
- Google Calendar, Outlook / Microsoft 365 and any CalDAV server.
- One client for iOS, Android and the web.

## Architecture and stack

| Path        | Content                                                                |
| ----------- | ---------------------------------------------------------------------- |
| `apps/api/` | Spring Boot 4 / Java 25 API — LLM, calendar providers, MariaDB         |
| `apps/app/` | Expo / React Native client — one codebase for iOS, Android and the web |
| `e2e/`      | Playwright end-to-end tests of the web app against a local API         |
| `docs/`     | Shared assets                                                          |

```
client (apps/app) ──HTTP──▶ API (apps/api) ──▶ LLM (Mistral by default)
                                 ├──────────▶ Google / Microsoft / CalDAV
                                 └──────────▶ MariaDB (accounts, conversations)
```

Each app has its own detailed README: [API](apps/api/README.md) (contract, configuration, calendar
providers) and [client](apps/app/README.md) (screens, builds, store releases).

### Why a monorepo

The client and the API share a contract (`POST /chat`, `/chat/confirm`, `/connections`,
`/connect/*`) that evolves on both sides at once — the move to real calendars touched both former
repositories at every step. A single repository allows one PR per contract change, and a common CI
and security policy.

## Prerequisites

- JDK 25 or later (Maven is provided by the wrapper)
- Node.js 26 (the version used in CI) and npm
- Docker, for the local database and the end-to-end tests
- A [Mistral API key](https://console.mistral.ai), or any OpenAI-compatible endpoint

## Getting started

```sh
git clone git@github.com:julsql/jimi.git
cd jimi
make setup      # npm dependencies, git hooks, .env files copied from .env.example
```

Then edit the two `.env` files:

- `apps/api/.env`: set `MISTRAL_API_KEY`, and uncomment `DB_PASSWORD=jimi`.
- `apps/app/.env`: set `EXPO_PUBLIC_API_URL=http://localhost:8080`. **The example file points at the
  production API.**

```sh
make db         # local MariaDB (Docker, port 3306)
make api        # API on http://localhost:8080
make app        # web client on http://localhost:8081 (in a second terminal)
```

`make help` lists every target.

## Configuration

Everything is configured through environment variables, listed in
[`apps/api/.env.example`](apps/api/.env.example) and
[`apps/app/.env.example`](apps/app/.env.example). See the
[API configuration](apps/api/README.md#configuration) and the
[client configuration](apps/app/README.md#configuration). `.env` files are gitignored.

To link real calendars locally, follow the setup guides for
[Google](apps/api/docs/google-calendar-setup.md),
[Microsoft](apps/api/docs/microsoft-calendar-setup.md) and
[CalDAV](apps/api/docs/caldav-setup.md).

## Tests

```sh
make test       # API unit tests + client typecheck
make test-api   # API unit tests only
cd apps/app && npm test   # client unit tests
make test-e2e   # end-to-end tests
```

The end-to-end tests ([`e2e/`](e2e)) build the web app and drive it with Playwright: create an
event, edit it and delete it with confirmation. They start the real API with a throwaway MariaDB
container, a fake LLM and an in-memory calendar, so no real service or account is ever reached.
They need Docker and ports 18080, 18090 and 18101. To use an installed Google Chrome instead of
Playwright's Chromium: `E2E_BROWSER_CHANNEL=chrome make test-e2e`. The web build they produce
overwrites `apps/app/dist`.

## Deployment and releases

| Workflow         | Trigger                      | Role                                                        |
| ---------------- | ---------------------------- | ----------------------------------------------------------- |
| `api`            | `apps/api/**`                | `mvnw test`, then the `ghcr.io/julsql/jimi/api` image       |
| `app`            | `apps/app/**`                | typecheck, tests, web build, then `ghcr.io/julsql/jimi/app` |
| `e2e`            | `apps/**`, `e2e/**`          | Playwright end-to-end tests                                 |
| `security`       | every PR, weekly             | gitleaks, CodeQL, `npm audit`, Trivy on both images         |
| `release-please` | push to `main`               | versions, changelogs and tags per app (`api-v*`, `app-v*`)  |
| `store-release`  | app release, or run manually | Android and iOS builds sent to the stores                   |

A push to `main` publishes the image, then notifies Keel, which redeploys on k3s (manifests live in
the server repository, `k3s/jimi/`). Native builds are published when the app is released: see the
[client README](apps/app/README.md#store-release-automatic).

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md). Commits follow
[Conventional Commits](https://www.conventionalcommits.org), with the app as scope.

## License

MIT — see the `LICENSE` of each app.
