# API internals

## How a message is processed

```
 user message ─▶ ChatController ─▶ ChatService
                                     ├─ LlmClient: "extract structured JSON"
                                     ├─ missing info ─▶ save draft, return conversationId
                                     └─ otherwise ─▶ CalendarProvider
                                                     (Google, Microsoft, CalDAV or local agenda)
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
[`global/Prompts.java`](../src/main/java/com/tsp/jimi_api/global/Prompts.java).

## Architecture

The controllers stay thin; logic lives in services.

```
ChatController   →  ChatService  →  LlmClient (interface)
                                    └─ OpenAiCompatibleLlmClient
                                 →  ConversationService → ConversationRepository, ChatContextRepository
                                 →  CalendarService     → CalendarProvider
                                                          ├─ GoogleCalendarProvider
                                                          ├─ MicrosoftCalendarProvider
                                                          ├─ CalDavCalendarProvider
                                                          └─ LocalDbCalendarProvider → AgendaRepository

AgendaController →  AgendaRepository
ConnectController, MicrosoftConnectController → OAuth and CalDAV linking
```

Key files:

| Concern                       | File |
|-------------------------------|------|
| Tweak the LLM prompt          | [`global/Prompts.java`](../src/main/java/com/tsp/jimi_api/global/Prompts.java) |
| Add an LLM provider           | new impl of [`services/llm/LlmClient`](../src/main/java/com/tsp/jimi_api/services/llm/LlmClient.java) |
| Add a calendar provider       | new impl of [`services/calendar/CalendarProvider`](../src/main/java/com/tsp/jimi_api/services/calendar/CalendarProvider.java) |
| Change request/response shape | [`records/ChatApiRequest.java`](../src/main/java/com/tsp/jimi_api/records/ChatApiRequest.java), [`ChatApiResponse.java`](../src/main/java/com/tsp/jimi_api/records/ChatApiResponse.java), [`ChatController.java`](../src/main/java/com/tsp/jimi_api/controllers/ChatController.java) |
| Change local agenda storage   | [`entities/Agenda.java`](../src/main/java/com/tsp/jimi_api/entities/Agenda.java), [`services/calendar/local/LocalDbCalendarProvider.java`](../src/main/java/com/tsp/jimi_api/services/calendar/local/LocalDbCalendarProvider.java) |
| Multi-turn conversation logic | [`services/ConversationService.java`](../src/main/java/com/tsp/jimi_api/services/ConversationService.java) |

## Database

Hibernate keeps the entity tables up to date (`ddl-auto=update`); the lock table comes from
[`schema.sql`](../src/main/resources/schema.sql).
[`create.sql`](../src/main/resources/create.sql) documents the original tables.

- **`agenda`** — events of the local agenda
  (`id`, `date`, `type`, `begin_time`, `end_time`, `title`, `user_id`).
- **`conversation`** — drafts and pending confirmations keyed by UUID
  (`status`, partial `draft_json`, `history_json`, timestamps).
- **`chat_context`** — rolling conversation memory per user.
- **`app_user`** — last activity and key hash.
- **`calendar_account`** — encrypted calendar tokens.
- **`shedlock`** — lock of the scheduled retention job.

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
