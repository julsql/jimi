# JIMI end-to-end tests

Playwright tests of the [web app](../apps/app/README.md) against the real [API](../apps/api/README.md) of
[JIMI](../README.md).

## Features

- Create, edit and delete an event, with confirmation
- Throwaway MariaDB container, fake LLM and in-memory calendar: no real service or account is reached

## Getting started

### Prerequisites

JDK 25+, Node.js 26, Docker, and free ports 18080, 18090 and 18101.

### Installation

From the repository root:

```sh
make setup
```

## Configuration

`E2E_BROWSER_CHANNEL=chrome` uses the installed Google Chrome instead of Playwright's Chromium.

## Tests

From the repository root:

```sh
make test-e2e
```

The web build overwrites `apps/app/dist`.
