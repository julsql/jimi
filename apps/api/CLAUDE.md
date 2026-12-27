# CLAUDE.md

Pointers for future Claude sessions on this repo. Keep it short — code is the
source of truth, this is just orientation.

## Project in one paragraph

JIMI API is a Spring Boot 4 / Java 25 chatbot backend. The user posts a
natural-language message; the API asks an LLM (default: **Mistral AI**, free
tier, OpenAI-compatible) to extract structured intent and acts on it through the
`CalendarProvider` abstraction.

**Two modes, chosen by `calendarMode` on the `/chat` request:**
- **legacy** (`calendarMode=false` — the DEFAULT, and what already-deployed apps
  send): events live in JIMI's own `agenda` table (`LocalDbCalendarProvider`).
  CREATE/EDIT/DELETE happen directly, `GET /agenda` lists them — the pre-pivot
  contract. No connection, no confirmation.
- **calendar** (`calendarMode=true`): acts on the user's **connected** calendar
  (Google primary, plus CalDAV / Microsoft). No local copy of events. If nothing
  is connected → `NEEDS_CONNECTION`. EDIT/DELETE → `AWAITING_CONFIRMATION`.

Multi-turn flows (missing info, or a pending edit/delete) are persisted in a
`conversation` table and resumed via `conversationId`.

**Safety model (calendar mode):** the LLM never executes a destructive action.
CREATE is written directly. EDIT/DELETE return `AWAITING_CONFIRMATION`; the
calendar is only touched after the user confirms via `POST /chat/confirm`, which
acts on the recorded event ids **without re-consulting the LLM**. (Legacy mode
keeps the old direct edit/delete, since deployed apps don't handle confirmation.)
See `ChatService`.

> Per-provider setup guides live in `docs/` (google / microsoft / caldav).
>
> **OAuth/Google:** see `docs/google-calendar-setup.md`. Tokens are stored
> AES-256-GCM encrypted (`TokenCipher`, key `TOKEN_ENCRYPTION_KEY`); only the
> `calendar.events` scope is requested; no calendar content is persisted.
> Endpoints: `POST /connect/ticket`, `GET /connect/google?ticket=`, `GET /oauth/google/callback`,
> `GET /connections`, `DELETE /connect/google`.
>
> **CalDAV:** see `docs/caldav-setup.md`. Not OAuth — HTTP Basic auth (username
> + app-specific password) against a calendar **collection URL** the user
> supplies directly (no principal/calendar-home discovery). The whole
> `{server,username,password}` blob is encrypted with the same `TokenCipher`
> into `access_token_enc` (refresh token stays null, collection URL mirrored
> into `account_email` for display). Endpoints: `POST /connect/caldav` (JSON
> body, validated with a `PROPFIND`), `DELETE /connect/caldav?userId=`;
> `GET /connections` lists caldav automatically. iCalendar build/parse lives in
> `services/calendar/caldav/CalDavICalMapper` (pure, unit-tested); CRUD uses
> `RestTemplate` with PROPFIND/REPORT/PUT/DELETE.
> **No schema change** — reuses the `calendar_account` table.
>
> **Microsoft:** see `docs/microsoft-calendar-setup.md`. OAuth (Entra ID), scope
> `Calendars.ReadWrite`, via Graph (`/me/calendarView`, `/me/events`). Token
> refresh lives in `MicrosoftTokenStore` (not `CalendarAccountService`).
> Endpoints in `MicrosoftConnectController`: `GET /connect/microsoft`,
> `GET /oauth/microsoft/callback`, `DELETE /connect/microsoft`. RRULE is
> written as Graph `patternedRecurrence` (`MicrosoftRecurrence`), not read back.

## Authentication

Every user-scoped endpoint goes through `UserAuthService`: the `X-Jimi-Key`
header (per-install secret, SHA-256 stored in `app_user.secret_hash`) must own
the `userId`. The first key claims it, dropping linked calendars and
conversation memory. Keyless requests only reach the legacy local agenda of
unclaimed users without a connected calendar. OAuth start URLs take a ticket
from `POST /connect/ticket`, and the OAuth callback links nothing: the app
confirms with `POST /connect/complete`. Return URLs are limited to `jimi://` and
the CORS origins. CalDAV URLs must be public https (`CalDavUrlGuard`). A locked-out owner is recovered by setting
`secret_hash` to NULL.

## Build / run

```shell
./mvnw -DskipTests compile        # quick check
./mvnw -DskipTests package        # produces target/jimi-api.jar
./run.sh                          # local run — sources .env then mvnw spring-boot:run
docker compose -f docker-compose.db.yml up -d   # local MariaDB only (run the jar/./run.sh alongside)
```

Required env vars to actually start: `DB_PASSWORD`, `MISTRAL_API_KEY` (or
`LLM_API_KEY`). They live in `.env` at project root (gitignored, template in
`.env.example`). Defaults for everything else live in `application.yml`.

`mvn` and `./mvnw` are interchangeable; the wrapper just pins a Maven version
for reproducibility.

## Deployment model (k3s + GHCR + Keel)

The api is deployed **independently from the web frontend** — the
Android client and the browser both consume the same public API URL,
so the API stack stands on its own.

Flow (fully automated, no SSH):

- Push to `main` touching `apps/api/` runs `.github/workflows/api.yml` (monorepo
  root): `./mvnw test`, then the image is pushed to **GHCR** (`ghcr.io/julsql/jimi/api`, tagged
  `latest` + commit SHA).
- **Keel** polls GHCR from inside the cluster and rolls out the
  Deployment automatically when the `latest` digest changes.
- The k8s manifests (Deployment / Service / Ingress / secrets) live in
  the server repo (`k3s/jimi/`), not here — that's where env vars, the
  public host and TLS are configured.

For local dev, `docker-compose.db.yml` still spins up a throwaway
MariaDB (see the Build/run section).

## Architecture (modernised 2026-04)

Logic lives in services; the controller only validates and delegates.

```
ChatController  →  ChatService  →  LlmClient (interface)
                                    └─ OpenAiCompatibleLlmClient (impl)
                              →  ConversationService  →  ConversationRepository
                              →  AgendaService        →  AgendaRepository
```

- **`services/llm/LlmClient`** — provider-agnostic chat-completion interface.
  Swap providers by wiring a different bean. The default impl
  (`OpenAiCompatibleLlmClient`) talks to any OpenAI-compatible
  `/chat/completions` endpoint and is configured via `LlmProperties`
  (`llm.url`, `llm.model`, `llm.api-key`). Default points at Mistral; works
  unchanged for Groq, OpenRouter, Ollama, etc.
- **`services/ChatService`** — one HTTP turn:
  1. resume an in-progress `Conversation` if `conversationId` is given,
  2. append the new user message to history,
  3. call the LLM with `Prompts.extraction()`,
  4. if `EventExtraction` is incomplete → persist a draft, return
     `AWAITING_INFO` with `conversationId` + `missingFields`,
  5. otherwise dispatch to `AgendaService` and return `COMPLETED`.
- **`global/Prompts`** — LLM system prompts. The extraction prompt requires
  the LLM to output a strict JSON object including a `missing_fields` array,
  which the server uses (alongside its own check) to decide whether to ask
  for more.

## API contract

`POST /chat` body:

```json
{ "userId": "u1", "message": "...", "conversationId": null }
```

Response:

```json
{
  "conversationId": "<uuid|null>",
  "status": "AWAITING_INFO" | "AWAITING_CONFIRMATION" | "NEEDS_CONNECTION" | "COMPLETED" | "CANCELLED",
  "message": "assistant reply for the user",
  "missingFields": ["title", "start"],
  "eventUrl": "<deep link|null>"
}
```

`GET /` — health check returning the logo PNG.

## Swagger / OpenAPI

- UI: `http://localhost:8080/swagger-ui.html`
- Spec: `http://localhost:8080/v3/api-docs`
- Generated by **springdoc-openapi** 3.2.0 (the only Swagger lib — Springfox
  has been removed because it is incompatible with Spring Boot 3+).

If you add an endpoint, annotate it with `@Operation` and `@ApiResponses`
following `ChatController` as the reference.

## Database

Tables are defined in `src/main/resources/create.sql`:

- `agenda` — calendar events (`id`, `date`, `type`, `begin_time`, `end_time`,
  `title`, `user_id`).
- `conversation` — in-progress LLM extraction drafts keyed by UUID. Stores
  the partial draft JSON, the full chat history JSON, status
  (`AWAITING_INFO` / `COMPLETED`…), and timestamps.
- `chat_context` (rolling memory), `app_user` (activity + key hash),
  `calendar_account` (encrypted tokens), `shedlock` (`schema.sql`).

`spring.jpa.hibernate.ddl-auto=update` will keep the schema in sync at boot.

## Conventions to keep

- Controllers stay thin — never put LLM/DB logic back in there.
- New LLM providers: implement `LlmClient` and register the bean. Don't add
  provider-specific code to `ChatService`.
- DTOs in `records/` use `org.json` (`JSONObject`/`JSONArray`) for
  serialization — match that style rather than introducing Jackson ad hoc.
- Secrets only via env vars, loaded from `.env` (gitignored). Never paste
  a real key into `application.yml`, code, or commit messages.
- Prompts go in `global/Prompts.java`, not back into `Shared.java`.

## Common gotchas

- The LLM must return strict JSON. We turn on `response_format: json_object`
  via `llm.json-mode: true` (Groq, OpenAI, OpenRouter support it; Ollama in
  newer versions too). If you switch to a provider that doesn't, set
  `llm.json-mode: false` and tighten the prompt instead.
- `EventExtraction` falls back to `category=OTHER` when JSON parsing fails,
  so a malformed LLM reply still produces a usable response — but it means
  silent failures look like off-topic answers. Log the raw content if
  debugging extraction issues.
- The legacy multi-turn pattern (frontend re-sending full message history)
  is **gone**. Server-side state via `conversationId` replaces it. Don't
  resurrect the old `UserMessages`/`UserMessage`/`UserAnswer` records.

## Files most likely relevant when changing things

| Change                              | Touch                                                 |
|-------------------------------------|-------------------------------------------------------|
| Tweak how the LLM is prompted       | `global/Prompts.java`                                 |
| Add a new LLM provider              | new impl of `services/llm/LlmClient`                  |
| Change request/response shape       | `records/ChatApiRequest.java`, `records/ChatApiResponse.java`, `controllers/ChatController.java` |
| Change how events are stored        | `entities/Agenda.java`, `services/AgendaService.java`, `resources/create.sql` |
| Change multi-turn behaviour         | `services/ConversationService.java`                   |
| Add a new endpoint                  | new `@RestController` + service; mirror `ChatController` swagger annotations |
