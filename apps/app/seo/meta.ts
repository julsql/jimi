export const SITE_URL = 'https://jimi.julsql.fr';

export interface PageMeta {
  title: string;
  description: string;
  /** Absent for pages that must not be indexed. */
  canonical?: string;
}

const HOME: PageMeta = {
  title: 'Jimi — Chatbot calendar assistant',
  description:
    'Jimi is a free chatbot calendar assistant: create, edit, delete and check your events in ' +
    'plain language, with Google Calendar, Outlook or Apple/CalDAV.',
  canonical: `${SITE_URL}/`,
};

const PAGES: Record<string, PageMeta> = {
  '/': HOME,
  // `/` redirects to `/home`: both are the same page, `/` is the canonical one.
  '/home': HOME,
  '/about': {
    title: 'About — Jimi',
    description:
      'About Jimi, the chatbot calendar assistant: connected calendars, your data and useful links.',
    canonical: `${SITE_URL}/about`,
  },
  '/privacy': {
    title: 'Privacy Policy — Jimi',
    description: 'What data Jimi, the chatbot calendar assistant, processes and how to delete it.',
    canonical: `${SITE_URL}/privacy`,
  },
  '/support': {
    title: 'Support — Jimi',
    description: 'Get help with Jimi, the chatbot calendar assistant, and contact support.',
    canonical: `${SITE_URL}/support`,
  },
  '/terms': {
    title: 'Terms of Service — Jimi',
    description: 'The rules for using Jimi, the chatbot calendar assistant.',
    canonical: `${SITE_URL}/terms`,
  },
};

/** Metadata of a route. Unlisted routes (OAuth return, error…) are not indexable. */
export function pageMeta(pathname: string): PageMeta {
  return PAGES[pathname] ?? { title: 'Jimi', description: HOME.description };
}
