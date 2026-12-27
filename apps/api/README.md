# JIMI API

A Spring Boot 4 backend for the JIMI calendar assistant. The user
sends a natural-language message ("Plan a meeting tomorrow at 2pm");
the API asks an LLM to extract structured event data and acts on the
user's connected calendar (Google, Microsoft, CalDAV), or on a local
MariaDB `agenda` table for older apps. When the LLM doesn't have enough
info, the API parks a draft conversation server-side and asks for the
missing fields.

The iOS/Android/web client lives next door in
[`apps/app`](../app) — see the [monorepo README](../../README.md).

## Table of contents

- [How it works](#how-it-works)
- [Stack](#stack)
- [Quickstart](#quickstart)
- [Configuration](#configuration)
- [API contract](#api-contract)
- [Architecture](#architecture)
- [Database](#database)
- [Swapping LLM provider](#swapping-llm-provider)
- [Deployment](#deployment)
- [License](#license)
- [Authors](#authors)

## How it works

```
                   ┌──────────────────────────────────────┐
 user message      │  ChatController                      │
─────────────────▶ │     ↓                                │
                   │  ChatService                         │
                   │     ├─── LlmClient (Mistral default) │
                   │     │      "extract structured JSON" │
                   │     │                                │
                   │     ├─── if missing info             │
                   │     │      → save draft + return     │
                   │     │        conversationId          │
                   │     │                                │
                   │     └─── else → AgendaService.crud() │
                   │              → MariaDB               │
                   └──────────────────────────────────────┘
```

1. **First turn** — frontend posts `{ userId, message, conversationId: null }`.
2. **Extraction** — the LLM returns a strict JSON object: category
   (`CREATE`/`EDIT`/`DELETE`/`GET`/`OTHER`), event fields, missing
   fields, and a friendly reply.
3. **If incomplete** — the API persists a draft `conversation` row
   and returns `status: AWAITING_INFO` with the `conversationId` and
   the list of `missingFields`. The frontend echoes the
   `conversationId` with the user's next message.
4. **If complete** — a creation is written immediately. In calendar
   mode (`calendarMode: true`), an edit or deletion returns
   `AWAITING_CONFIRMATION` and is applied only by `POST /chat/confirm`.

The extraction prompt is written to **never hallucinate**: when info is
missing, the LLM asks rather than inventing. See
[`global/Prompts.java`](src/main/java/com/tsp/jimi_api/global/Prompts.java).

## Stack

- **Spring Boot 4** + **Java 25** (built with Maven)
- **MariaDB 12.3 LTS** (via Hibernate / Spring Data JPA, `ddl-auto=update`)
- **Mistral AI** by default — any OpenAI-compatible
  `/chat/completions` endpoint works (Groq, Ollama, OpenRouter…)
- **springdoc-openapi 3.2** for the live OpenAPI / Swagger UI
- Docker Compose for the local database

## Quickstart

```bash
git clone git@github.com:julsql/jimi.git
cd jimi/apps/api

cp .env.example .env
# set MISTRAL_API_KEY and DB_PASSWORD=jimi

docker compose -f docker-compose.db.yml up -d   # MariaDB only
./run.sh                                        # loads .env, mvnw spring-boot:run
```

Open Swagger UI at <http://localhost:8080/swagger-ui.html>.

## Configuration

`application.yml` reads everything from environment variables with
safe defaults. Secrets live in `.env` (gitignored). **Never commit
credentials.**

| Variable             | Purpose                              | Default                                                |
|----------------------|--------------------------------------|--------------------------------------------------------|
| `MISTRAL_API_KEY`    | LLM API key — **required**           | _(empty — required)_                                   |
| `LLM_API_KEY`        | Fallback if `MISTRAL_API_KEY` unset  | _(empty)_                                              |
| `LLM_URL`            | Chat-completions endpoint            | `https://api.mistral.ai/v1/chat/completions`           |
| `MISTRAL_MODEL`      | Model name (`LLM_MODEL` also works)  | `ministral-14b-latest`                                 |
| `DB_URL`             | JDBC URL                             | `jdbc:mariadb://localhost:3306/JIMI…`                  |
| `DB_USERNAME`        | DB user                              | `jimi`                                                 |
| `DB_PASSWORD`        | DB password                          | _(empty — set it)_                                     |
| `CORS_ALLOWED_ORIGINS` | Browser origins allowed (comma-separated) | `https://jimi.julsql.fr`                         |
| `TOKEN_ENCRYPTION_KEY` | Encrypts calendar tokens           | _(empty — connections disabled)_                       |
| `SPRING_PROFILES_ACTIVE` | Spring profile                   | `prod`                                                 |

OAuth, provider toggles and retention variables are listed in
[`.env.example`](.env.example).

## Authentication

Each install sends a random secret in the `X-Jimi-Key` header on every
user-scoped request; only its SHA-256 is stored. The first key seen for a
`userId` claims it (linked calendars and conversation memory are dropped at
that point, so an existing user reconnects once). A wrong key gets `401`.
Without a key, only the legacy local agenda of unclaimed users without a
connected calendar is reachable.

## API contract

### `POST /chat` — natural-language turn (LLM)

**Request**

```json
{
  "userId": "user-123",
  "message": "Plan a meeting tomorrow at 2pm",
  "conversationId": null
}
```

`conversationId` is `null` for a fresh request, or the value
returned by a previous response.

**Response — info still missing (HTTP 200)**

```json
{
  "conversationId": "9f8e7d6c-...",
  "status": "AWAITING_INFO",
  "message": "Sure! When does the meeting end? 🙂",
  "missingFields": ["end_time"]
}
```

The frontend keeps `conversationId` and re-sends it with the user's
next message. The server merges the new info into the stored draft.

**Response — completed (HTTP 200)**

```json
{
  "conversationId": null,
  "status": "COMPLETED",
  "message": "Done! Meeting added tomorrow from 14:00 to 15:00.",
  "missingFields": [],
  "eventUrl": "https://…"
}
```

Other statuses: `AWAITING_CONFIRMATION`, `NEEDS_CONNECTION`.

**Response — error (HTTP 400)**

```json
{ "error": "Chat request failed.", "reason": "Incorrect or missing user id." }
```

### Other endpoints

| Endpoint | Purpose |
|----------|---------|
| `POST /chat/confirm` | Apply or discard a proposed edit/delete |
| `POST /connect/ticket` | Short-lived ticket for the OAuth start URL |
| `GET /connect/{google,microsoft}?ticket=` | OAuth consent redirect |
| `POST /connect/complete` | Confirm the OAuth authorization returned by the callback |
| `POST /connect/caldav` | Link a CalDAV calendar (public https URL only) |
| `DELETE /connect/{provider}?userId=` | Disconnect |
| `GET /connections?userId=` | Linked providers |
| `DELETE /user?userId=` | Delete all the user's data |
| `GET /agenda?userId=` | Legacy local agenda (older apps) |
| `GET /config`, `GET /privacy/retention` | Public runtime config |

### `GET /` — health-check

Returns the JIMI logo as PNG (used by uptime checks).

### Swagger / OpenAPI

- UI: <http://localhost:8080/swagger-ui.html>
- JSON: <http://localhost:8080/v3/api-docs>
- Production: <https://jimi-api.julsql.fr/swagger-ui/index.html>

## Architecture

The controller stays thin; logic lives in services.

```
ChatController  →  ChatService          →  LlmClient (interface)
                                            └─ OpenAiCompatibleLlmClient
                                        →  ConversationService → ConversationRepository
                                        →  AgendaService       → AgendaRepository

AgendaController →  AgendaService       →  AgendaRepository
```

Key files:

| Concern                              | File                                                                                                  |
|--------------------------------------|-------------------------------------------------------------------------------------------------------|
| Tweak the LLM prompt                 | [`global/Prompts.java`](src/main/java/com/tsp/jimi_api/global/Prompts.java)                           |
| Add an LLM provider                  | new impl of [`services/llm/LlmClient`](src/main/java/com/tsp/jimi_api/services/llm/LlmClient.java)   |
| Change request/response shape        | [`records/ChatApiRequest.java`](src/main/java/com/tsp/jimi_api/records/ChatApiRequest.java), [`ChatApiResponse.java`](src/main/java/com/tsp/jimi_api/records/ChatApiResponse.java), [`ChatController.java`](src/main/java/com/tsp/jimi_api/controllers/ChatController.java) |
| Change agenda persistence            | [`entities/Agenda.java`](src/main/java/com/tsp/jimi_api/entities/Agenda.java), [`services/AgendaService.java`](src/main/java/com/tsp/jimi_api/services/AgendaService.java), [`resources/create.sql`](src/main/resources/create.sql) |
| Multi-turn conversation logic        | [`services/ConversationService.java`](src/main/java/com/tsp/jimi_api/services/ConversationService.java) |

## Database

Tables, defined in
[`src/main/resources/create.sql`](src/main/resources/create.sql)
and auto-applied by Hibernate (`ddl-auto=update`):

- **`agenda`** — calendar events
  (`id`, `date`, `type`, `begin_time`, `end_time`, `title`, `user_id`).
- **`conversation`** — in-progress draft extractions keyed by UUID
  (`status`, partial `draft_json`, full `history_json`, timestamps).
  Drafts are marked `COMPLETED` once the action is applied.

## Swapping LLM provider

The `LlmClient` interface is provider-agnostic. The default
implementation, `OpenAiCompatibleLlmClient`, talks to any
OpenAI-compatible `/chat/completions` endpoint. Swap by overriding
`LLM_URL` / `LLM_MODEL` (and the matching API key):

| Provider   | `LLM_URL`                                         | Sample `LLM_MODEL`                  |
|------------|---------------------------------------------------|-------------------------------------|
| Mistral    | `https://api.mistral.ai/v1/chat/completions`      | `ministral-14b-latest`              |
| Groq       | `https://api.groq.com/openai/v1/chat/completions` | `llama-3.3-70b-versatile`           |
| OpenRouter | `https://openrouter.ai/api/v1/chat/completions`   | `meta-llama/llama-3.3-70b-instruct` |
| Ollama     | `http://localhost:11434/v1/chat/completions`      | `llama3.1`                          |

For providers that don't support `response_format: json_object`, set
`llm.json-mode: false` in `application.yml` and rely on the prompt
alone.

## Deployment

The API runs on **k3s**, deployed independently from the frontend
(the Android client and the browser both hit the same public API
URL). Deployment is fully automated — no SSH, no manual steps:

1. Push to `main` (or trigger it manually) runs
   [`.github/workflows/api.yml`](../../.github/workflows/api.yml)
   (monorepo root), which runs the tests, builds the Docker image and
   pushes it to **GHCR** (`ghcr.io/julsql/jimi/api`), tagged `latest` +
   the commit SHA. Only changes under `apps/api/` trigger it.
2. The CI then pings the server (Keel webhook), which updates its
   pods automatically.

The k8s manifests (Deployment, Service, Ingress, secrets) live in the
server repo (`k3s/jimi/`), not here. Configuration that used to sit in
the prod compose (env vars, the public host, TLS) is now expressed
there.

## License

MIT — see [LICENSE](LICENSE).

## Authors

- Jul SQL
