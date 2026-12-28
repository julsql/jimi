# Monorepo notes

## Why a monorepo

The client and the API share a contract (`POST /chat`, `/chat/confirm`, `/connections`,
`/connect/*`) that evolves on both sides at once — the move to real calendars touched both former
repositories at every step. A single repository allows one PR per contract change, and a common CI
and security policy.

## Workflows

| Workflow         | Trigger                      | Role                                                        |
| ---------------- | ---------------------------- | ----------------------------------------------------------- |
| `api`            | `apps/api/**`                | `mvnw test`, then the `ghcr.io/julsql/jimi/api` image       |
| `app`            | `apps/app/**`                | typecheck, tests, web build, then `ghcr.io/julsql/jimi/app` |
| `e2e`            | `apps/**`, `e2e/**`          | Playwright end-to-end tests                                 |
| `security`       | every PR, weekly             | gitleaks, CodeQL, `npm audit`, Trivy on both images         |
| `release-please` | push to `main`               | versions, changelogs and tags per app (`api-v*`, `app-v*`)  |
| `store-release`  | app release, or run manually | Android and iOS builds sent to the stores                   |
