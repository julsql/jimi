# API contract

## Authentication

Each install sends a random secret in the `X-Jimi-Key` header on every
user-scoped request; only its SHA-256 is stored. The first key seen for a
`userId` claims it (linked calendars and conversation memory are dropped at
that point, so an existing user reconnects once). A wrong key gets `401`.
Without a key, only the legacy local agenda of unclaimed users without a
connected calendar is reachable.

## Chat

**Request**

```json
{
  "userId": "user-123",
  "message": "Plan a meeting tomorrow at 2pm",
  "conversationId": null,
  "calendarMode": true,
  "timezone": "Europe/Paris"
}
```

`calendarMode: true` acts on the connected calendar; when omitted, events go to the local agenda
(older apps). `timezone` is the user's IANA zone.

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

Other statuses: `AWAITING_CONFIRMATION`, `NEEDS_CONNECTION`. To confirm or discard a proposed
edit or deletion:

```json
POST /chat/confirm
{ "userId": "user-123", "conversationId": "9f8e7d6c-...", "confirmed": true }
```

**Response — error (HTTP 400)**

```json
{ "error": "Chat request failed.", "reason": "Incorrect or missing user id." }
```

## Other endpoints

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

`GET /` is the health check (returns the logo). Swagger: `/swagger-ui.html`, JSON on `/v3/api-docs`.

## Calendar providers

Setup guides: [Google](google-calendar-setup.md),
[Microsoft](microsoft-calendar-setup.md), [CalDAV](caldav-setup.md).

Only changes a calendar really receives are announced for confirmation. What cannot be applied is
refused, and nothing is written:

| Change                  | Google               | Microsoft                              | CalDAV  |
|-------------------------|----------------------|----------------------------------------|---------|
| Reminder                | yes                  | yes                                    | yes     |
| Recurrence              | yes, except on one occurrence of a series | daily to yearly rules Graph can express, except on one occurrence of a series | yes |
| Switch to all-day       | yes                  | yes                                    | yes     |
| PRO / PERSONAL type     | no                   | no                                     | no      |
| Timezone without a time | no                   | no                                     | no      |
