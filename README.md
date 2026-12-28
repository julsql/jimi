<p align="center"><img src="docs/jimi.png" alt="JIMI" width="120"></p>

# JIMI

Conversational calendar assistant: write "Add a meeting tomorrow at 2pm", an LLM extracts the intent,
and the API acts on your real calendar or asks for what is missing. Spring Boot API and Expo / React
Native client.

> [Web](https://jimi.julsql.fr) ·
> [Play Store](https://play.google.com/store/apps/details?id=fr.tsp.jimithechatbot) ·
> [API](https://jimi-api.julsql.fr/swagger-ui/index.html)

<p align="center">
  <img src="docs/screenshots/web-chat.png" alt="Chat screen (web)" width="80%">
</p>

<p align="center">
  <img src="docs/screenshots/iphone-chat.png" alt="Chat on iPhone: adding a meeting" width="30%">
  <img src="docs/screenshots/android-chat.png" alt="Chat on Android: adding a meeting" width="30%">
</p>

## Features

- Create, list, edit and delete events in natural language, in the language of your message
- Missing information is asked for, never invented
- Edits and deletions are applied only after you confirm; creations are immediate
- Google Calendar, Microsoft 365 and any CalDAV server
- One client for iOS, Android and the web

## Components

- [`apps/api`](apps/api/README.md) — API: LLM, calendar providers, MariaDB
- [`apps/app`](apps/app/README.md) — iOS, Android and web client
- [`e2e`](e2e/README.md) — End-to-end tests of the web app

Why a monorepo and what CI does: [docs/monorepo.md](docs/monorepo.md).

## Getting started

### Prerequisites

- JDK 25+ and Node.js 26
- Docker (local database, end-to-end tests)
- A [Mistral API key](https://console.mistral.ai), or any OpenAI-compatible endpoint

### Installation

```sh
git clone git@github.com:julsql/jimi.git
cd jimi
make setup      # npm dependencies, git hooks, .env files
```

### Run

```sh
make db         # local MariaDB (port 3306)
make api        # http://localhost:8080
make app        # http://localhost:8081, in a second terminal
```

`make help` lists every target.

## Configuration

- `apps/api/.env`: set `MISTRAL_API_KEY` and uncomment `DB_PASSWORD`
- `apps/app/.env`: set `EXPO_PUBLIC_API_URL=http://localhost:8080` (**the example file points at the
  production API**)

To link real calendars: [Google](apps/api/docs/google-calendar-setup.md),
[Microsoft](apps/api/docs/microsoft-calendar-setup.md), [CalDAV](apps/api/docs/caldav-setup.md).

## Tests

```sh
make test                   # API unit tests and client typecheck
cd apps/app && npm test     # client unit tests
make test-e2e               # end-to-end
```

## Deployment

A push to `main` publishes the changed app's image and **redeploys production** on k3s (manifests in the
server repository). Merging the release-please PR tags the app and **sends new Android and
iOS builds to the stores**. See [CONTRIBUTING.md](CONTRIBUTING.md).

## License

MIT: see [API](apps/api/LICENSE) and [client](apps/app/LICENSE).
