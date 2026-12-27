import * as WebBrowser from 'expo-web-browser';
import * as Linking from 'expo-linking';
import { ApiConstants } from './constants';
import { authHeaders } from './authHeaders';
import { pendingFromUrl } from './connectResult';

// Manages linking the user's real calendar and checking connection status.
// No calendar content is fetched here — JIMI reads/writes the calendar live on
// the server side; the app only triggers the connect flow and asks "which
// providers are connected?".
//
// Two connect shapes:
//   - OAuth  (Google, Microsoft) → open the provider consent screen in a
//     secure browser session, then poll /connections (the server records the
//     account during the OAuth callback).
//   - CalDAV (Apple iCloud / other) → POST credentials directly; the server
//     validates them and replies synchronously, so no polling is needed.

// Where the OAuth callback should bounce the user back to. On native this is
// the app's custom scheme (jimi://connected); on web it's the app's own https
// origin (e.g. https://jimi.julsql.fr/connected). We send it to the server so
// it redirects there — without this the web app got "Safari cannot open
// jimi://connected" and the connection never confirmed.
function buildReturnUrl(): string {
  return Linking.createURL('connected');
}

// OAuth providers. CalDAV is intentionally excluded — it has a different,
// credentials-based flow and is handled by `connectCalDav`.
export type OAuthProvider = 'google' | 'microsoft';
export type CalendarProvider = OAuthProvider | 'caldav';

export interface CalDavCredentials {
  serverUrl: string;
  username: string;
  password: string;
}

export interface CalDavResult {
  ok: boolean;
  reason?: string;
}

// Which calendar providers the server currently offers. Driven by deploy-time
// toggles on the API (GET /config): a provider that is disabled there is hidden
// from the connect picker, so access can be cut without an app release.
// On any failure we fall back to "all enabled" — the API's /connect guard stays
// the source of truth, so an over-optimistic UI just surfaces a server error.
const ALL_PROVIDERS: readonly CalendarProvider[] = ['google', 'microsoft', 'caldav'];

export async function fetchEnabledProviders(): Promise<CalendarProvider[]> {
  const url = `${ApiConstants.baseUrl}${ApiConstants.config}`;
  try {
    const res = await fetch(url, { method: 'GET', headers: { Accept: 'application/json' } });
    if (!res.ok) return [...ALL_PROVIDERS];
    const json = (await res.json()) as { providers?: Record<string, unknown> } | null;
    const providers = json?.providers;
    if (!providers || typeof providers !== 'object') return [...ALL_PROVIDERS];
    return ALL_PROVIDERS.filter((p) => providers[p] === true);
  } catch {
    return [...ALL_PROVIDERS];
  }
}

export async function fetchConnectedProviders(userId: string): Promise<string[]> {
  const url = `${ApiConstants.baseUrl}${ApiConstants.connections}?userId=${encodeURIComponent(userId)}`;
  const res = await fetch(url, {
    method: 'GET',
    headers: { Accept: 'application/json', ...(await authHeaders()) },
  });
  if (!res.ok) return [];
  const json = (await res.json()) as unknown;
  const providers = (json as { providers?: unknown })?.providers;
  return Array.isArray(providers)
    ? providers.filter((p): p is string => typeof p === 'string')
    : [];
}

export async function isCalendarConnected(userId: string): Promise<boolean> {
  return (await fetchConnectedProviders(userId)).length > 0;
}

// The consent screen is opened by a browser, which cannot send the auth header:
// trade it for a short-lived ticket first. Fetched ahead of the tap, as web
// browsers block a popup opened after a network round-trip.
export async function fetchConnectTicket(userId: string): Promise<string | null> {
  try {
    const res = await fetch(`${ApiConstants.baseUrl}${ApiConstants.connectTicket}`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', ...(await authHeaders()) },
      body: JSON.stringify({ userId }),
    });
    if (!res.ok) return null;
    const json = (await res.json()) as { ticket?: unknown };
    return typeof json.ticket === 'string' ? json.ticket : null;
  } catch {
    return null;
  }
}

// The authorization code is single use, and both the auth session and the
// /connected screen may receive it: confirm each one only once.
const completions = new Map<string, Promise<boolean>>();

// Proves to the server that this install is the one that started the flow.
export function completeConnect(userId: string, pending: string): Promise<boolean> {
  let completion = completions.get(pending);
  if (!completion) {
    completion = postCompletion(userId, pending);
    completions.set(pending, completion);
  }
  return completion;
}

async function postCompletion(userId: string, pending: string): Promise<boolean> {
  try {
    const res = await fetch(`${ApiConstants.baseUrl}${ApiConstants.connectComplete}`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', ...(await authHeaders()) },
      body: JSON.stringify({ userId, pending }),
    });
    return res.ok;
  } catch {
    return false;
  }
}

// Opens the provider's consent screen in a secure auth session, then verifies
// the link by polling /connections. Returns true once the calendar is
// connected. Shared by Google and Microsoft — only the path differs.
export async function connectOAuth(
  userId: string,
  provider: OAuthProvider,
  prefetchedTicket: string | null = null,
): Promise<boolean> {
  const ticket = prefetchedTicket ?? (await fetchConnectTicket(userId));
  if (!ticket) return false;
  const returnUrl = buildReturnUrl();
  const authUrl =
    `${ApiConstants.baseUrl}${ApiConstants.connect(provider)}?ticket=${encodeURIComponent(ticket)}` +
    `&returnUrl=${encodeURIComponent(returnUrl)}`;
  try {
    const result = await WebBrowser.openAuthSessionAsync(authUrl, returnUrl);
    const pending = result.type === 'success' ? pendingFromUrl(result.url) : null;
    if (pending) return completeConnect(userId, pending);
  } catch {
    // Session may be dismissed without a clean return (esp. on web, where the
    // /connected page confirms by itself) — the poll below is the source of truth.
  }
  return pollConnected(userId);
}

// CalDAV uses credentials instead of OAuth: POST them and trust the server's
// synchronous verdict. Returns `{ ok }` plus a human-readable `reason` on
// failure so the form can surface it inline.
export async function connectCalDav(
  userId: string,
  credentials: CalDavCredentials,
): Promise<CalDavResult> {
  const url = `${ApiConstants.baseUrl}${ApiConstants.connectCalDav}`;
  try {
    const res = await fetch(url, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
        ...(await authHeaders()),
      },
      body: JSON.stringify({ userId, ...credentials }),
    });
    if (res.ok) {
      const json = (await res.json().catch(() => null)) as { connected?: unknown } | null;
      return { ok: json?.connected === true };
    }
    const err = (await res.json().catch(() => null)) as { reason?: unknown } | null;
    const reason = typeof err?.reason === 'string' ? err.reason : undefined;
    return { ok: false, reason };
  } catch {
    return { ok: false, reason: 'Network error — check the server URL and your connection.' };
  }
}

export async function disconnect(userId: string, provider: CalendarProvider): Promise<void> {
  const url =
    `${ApiConstants.baseUrl}${ApiConstants.connect(provider)}?userId=${encodeURIComponent(userId)}`;
  const res = await fetch(url, { method: 'DELETE', headers: await authHeaders() });
  if (!res.ok) throw new Error(`Request failed with ${res.status}`);
}

async function pollConnected(userId: string, attempts = 5): Promise<boolean> {
  for (let i = 0; i < attempts; i++) {
    if (await isCalendarConnected(userId)) return true;
    await delay(600);
  }
  return false;
}

function delay(ms: number): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, ms));
}
