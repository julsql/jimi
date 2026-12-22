import { pageMeta } from './meta.ts';

const escape = (value: string) =>
  value.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/"/g, '&quot;');

/** Route served by an exported HTML file (`index.html` → `/`, `about.html` → `/about`). */
export function routeOf(file: string): string {
  return `/${file.replace(/\.html$/, '').replace(/(^|\/)index$/, '')}`;
}

/** Writes the route's title, description and canonical (or noindex) into the exported HTML. */
export function injectMeta(html: string, pathname: string): string {
  const { title, description, canonical } = pageMeta(pathname);
  const tags = [
    `<title>${escape(title)}</title>`,
    `<meta name="description" content="${escape(description)}"/>`,
    canonical
      ? `<link rel="canonical" href="${escape(canonical)}"/>`
      : '<meta name="robots" content="noindex"/>',
  ].join('');
  return html.replace(/<title[^>]*>[^<]*<\/title>/g, '').replace('</head>', () => `${tags}</head>`);
}
