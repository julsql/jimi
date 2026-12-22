// Post-export step: the static export doesn't emit per-page head tags.
import { readdirSync, readFileSync, writeFileSync } from 'node:fs';
import { injectMeta, routeOf } from '../seo/inject.ts';

const dist = new URL('../dist/', import.meta.url);

for (const file of readdirSync(dist).filter((name) => name.endsWith('.html'))) {
  const url = new URL(file, dist);
  writeFileSync(url, injectMeta(readFileSync(url, 'utf8'), routeOf(file)));
}
