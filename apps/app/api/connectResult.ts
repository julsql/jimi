// The OAuth return URL carries an authorization the app still has to confirm.
export function pendingFromUrl(url: string): string | null {
  return /[?&]pending=([A-Za-z0-9_-]+)/.exec(url)?.[1] ?? null;
}
