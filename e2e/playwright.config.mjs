import { defineConfig, devices } from "@playwright/test";

const API_PORT = 18080;
const WEB_PORT = 18101;
const LLM_PORT = 18090;

export const API_URL = `http://localhost:${API_PORT}`;
const WEB_URL = `http://localhost:${WEB_PORT}`;

// Set by run.sh: never let the tests reach another database.
if (!process.env.E2E_DB_PORT) throw new Error("Start the tests with e2e/run.sh");

export default defineConfig({
  testDir: "./tests",
  // The app's start-up probe uses one shared user id, which the API cannot yet create or
  // update from several requests at once.
  workers: 1,
  forbidOnly: !!process.env.CI,
  reporter: process.env.CI ? [["list"], ["html", { open: "never" }]] : "list",
  use: {
    ...devices["Desktop Chrome"],
    // E2E_BROWSER_CHANNEL=chrome uses the installed Google Chrome.
    channel: process.env.E2E_BROWSER_CHANNEL,
    baseURL: WEB_URL,
    timezoneId: "Europe/Paris",
    trace: "retain-on-failure",
  },
  webServer: [
    {
      command: "node fake-llm.mjs",
      url: `http://127.0.0.1:${LLM_PORT}`,
      env: { FAKE_LLM_PORT: String(LLM_PORT) },
    },
    {
      command:
        "./mvnw -B -q spring-boot:test-run -Dspring-boot.run.main-class=com.tsp.jimi_e2e.E2eApplication",
      cwd: "../apps/api",
      url: `${API_URL}/config`,
      timeout: 300_000,
      // Everything that could point at a real service or account is overridden.
      env: {
        SERVER_PORT: String(API_PORT),
        DB_URL: `jdbc:mariadb://127.0.0.1:${process.env.E2E_DB_PORT}/jimi_e2e`,
        DB_USERNAME: "jimi",
        DB_PASSWORD: "jimi",
        LLM_URL: `http://127.0.0.1:${LLM_PORT}/v1/chat/completions`,
        MISTRAL_API_KEY: "e2e-fake",
        LLM_API_KEY: "e2e-fake",
        CORS_ALLOWED_ORIGINS: WEB_URL,
        TOKEN_ENCRYPTION_KEY: "",
        GOOGLE_CLIENT_ID: "",
        GOOGLE_CLIENT_SECRET: "",
        MICROSOFT_CLIENT_ID: "",
        MICROSOFT_CLIENT_SECRET: "",
        RETENTION_ENABLED: "false",
      },
    },
    {
      command: `npm run build:web -- --clear && npx expo serve --port ${WEB_PORT}`,
      cwd: "../apps/app",
      url: WEB_URL,
      timeout: 300_000,
      env: { EXPO_PUBLIC_API_URL: API_URL },
    },
  ],
});
