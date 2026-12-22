import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import { injectMeta, routeOf } from '../seo/inject.ts';
import { pageMeta, SITE_URL } from '../seo/meta.ts';

const PUBLIC = ['/', '/about', '/privacy', '/support', '/terms'];
const read = (name) => readFileSync(new URL(`../public/${name}`, import.meta.url), 'utf8');

test('public pages have their own canonical, title and description', () => {
  for (const path of PUBLIC) {
    const meta = pageMeta(path);
    assert.equal(meta.canonical, `${SITE_URL}${path}`);
    assert.ok(meta.title);
    assert.ok(meta.description);
  }
});

test('/home is canonicalised to /', () => {
  assert.equal(pageMeta('/home').canonical, `${SITE_URL}/`);
});

test('technical routes are not indexable', () => {
  for (const path of ['/connected', '/error', '/unknown']) {
    assert.equal(pageMeta(path).canonical, undefined);
  }
});

test('sitemap lists exactly the public pages', () => {
  const locs = [...read('sitemap.xml').matchAll(/<loc>(.*?)<\/loc>/g)].map((m) => m[1]);
  assert.deepEqual(locs, PUBLIC.map((path) => `${SITE_URL}${path}`));
});

test('robots.txt points to the sitemap', () => {
  assert.match(read('robots.txt'), new RegExp(`^Sitemap: ${SITE_URL}/sitemap.xml$`, 'm'));
});

test('exported files map to their route', () => {
  assert.equal(routeOf('index.html'), '/');
  assert.equal(routeOf('about.html'), '/about');
});

test('tags are injected in the head, replacing any empty title', () => {
  const html = injectMeta('<head><title data-rh="true"></title></head>', '/terms');
  assert.equal(html.match(/<title/g).length, 1);
  assert.match(html, /<meta name="description" content="[^"]+"\/>/);
  assert.ok(html.includes(`<link rel="canonical" href="${SITE_URL}/terms"/>`));
});

test('non public pages get noindex instead of a canonical', () => {
  const html = injectMeta('<head></head>', '/connected');
  assert.ok(html.includes('<meta name="robots" content="noindex"/>'));
  assert.ok(!html.includes('canonical'));
});
