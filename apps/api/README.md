# JIMI API

Spring Boot (Java 25) backend of [JIMI](../../README.md): an LLM turns a message into a structured event
and the API acts on the user's calendar. MariaDB.

> [Swagger UI](https://jimi-api.julsql.fr/swagger-ui/index.html)

## Features

- Multi-turn extraction: missing fields are asked for and kept in a server-side draft
- Edits and deletions require explicit confirmation
- Google, Microsoft, CalDAV, plus a local agenda for older apps
- Per-install authentication, encrypted calendar tokens, automatic data retention

## Getting started

### Prerequisites

JDK 25+ (Maven wrapper included), Docker, and an LLM API key.

### Installation

```sh
cd apps/api
cp .env.example .env   # set MISTRAL_API_KEY, uncomment DB_PASSWORD
```

### Run

```sh
docker compose -f docker-compose.db.yml up -d   # MariaDB (down -v wipes the data)
./run.sh                                        # http://localhost:8080
```

## Configuration

Secrets live in `.env` (never commit it); OAuth, provider and retention variables are in
[`.env.example`](.env.example).

| Variable | Default | Role |
| --- | --- | --- |
| `MISTRAL_API_KEY` (or `LLM_API_KEY`) | none, required | LLM key |
| `LLM_URL`, `MISTRAL_MODEL` (or `LLM_MODEL`) | Mistral | Any OpenAI-compatible endpoint; set `llm.json-mode: false` if JSON mode is unsupported |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | local MariaDB defaults, empty password | Database |
| `CORS_ALLOWED_ORIGINS` | `https://jimi.julsql.fr` | Allowed browser origins |
| `TOKEN_ENCRYPTION_KEY` | empty | Calendar token encryption; empty disables connections |

## Usage

Swagger UI on <http://localhost:8080/swagger-ui.html>. Each install sends a random secret in
`X-Jimi-Key`; the first key seen for a `userId` claims it.

`POST /chat`:

```json
{ "userId": "user-123", "message": "Plan a meeting tomorrow at 2pm", "conversationId": null,
  "calendarMode": true, "timezone": "Europe/Paris" }
```

The response `status` is `COMPLETED`, `AWAITING_INFO` (send the returned `conversationId` with the next
message), `AWAITING_CONFIRMATION` (then `POST /chat/confirm` with `userId`, `conversationId`,
`confirmed`) or `NEEDS_CONNECTION`. Without `calendarMode`, events go to the local agenda.

Other routes: `/connect/*` and `/connections` (calendar linking), `DELETE /user`, `/agenda` (legacy),
`/config`, `/privacy/retention`, `GET /` (health check). Changing the PRO/PERSONAL type, or a timezone
without a time, is refused. The LLM prompt is in `global/Prompts.java`.

Details: [API contract](docs/api-contract.md), [internals](docs/internals.md).

## Tests

```sh
./mvnw test   # no database or network needed
```

End-to-end: [`e2e`](../../e2e/README.md).

## Deployment

A push to `main` touching `apps/api/` tests, publishes `ghcr.io/julsql/jimi/api` and **redeploys
production**.

## License

[MIT](LICENSE).
