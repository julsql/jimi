// Post-export step: the static export doesn't emit per-page head tags.
import { readdirSync, readFileSync, writeFileSync } from 'node:fs';
import { injectMeta, routeOf } from '../seo/inject.ts';

const dist = new URL('../dist/', import.meta.url);

for (const file of readdirSync(dist).filter((name) => name.endsWith('.html'))) {
  const url = new URL(file, dist);
  const html = readFileSync(url, 'utf8');
  // A page without its bundle renders but never becomes interactive.
  if (!html.includes('/_expo/static/js/')) throw new Error(`${file}: no JS bundle in the export`);
  writeFileSync(url, injectMeta(html, routeOf(file)));
}
