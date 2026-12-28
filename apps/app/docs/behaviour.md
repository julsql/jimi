# App behaviour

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
[`apps/api/.../global/Prompts.java`](../../api/src/main/java/com/tsp/jimi_api/global/Prompts.java).

### SEO (web)

Titles, descriptions and canonical URLs live in [`seo/meta.ts`](../seo/meta.ts); `build:web` writes
them into the exported HTML. A new public page goes there and in `public/sitemap.xml`
(`npm test` checks they match).
