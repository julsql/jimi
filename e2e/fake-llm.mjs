// OpenAI-compatible stand-in for the LLM: understands only the phrases used by the tests.
import { createServer } from "node:http";

// A week ahead, inside the window the API searches for events.
const day = new Date(Date.now() + 7 * 24 * 3600 * 1000).toISOString().slice(0, 10);
const at = (hour) => `${day}T${String(Number(hour) + 12).padStart(2, "0")}:00`;

function extract(message) {
  let match;
  if ((match = message.match(/^Add (.+) next week at (\d+)pm$/))) {
    const [, title, hour] = match;
    return {
      category: "CREATE",
      new_value: { title, start: at(hour) },
      response: `Added ${title}.`,
    };
  }
  if ((match = message.match(/^Move (.+) to (\d+)pm$/))) {
    const [, title, hour] = match;
    return { category: "EDIT", old_value: { title }, new_value: { start: at(hour) } };
  }
  if ((match = message.match(/^Delete (.+)$/))) {
    return { category: "DELETE", old_value: { title: match[1] } };
  }
  // Includes the app's start-up health probe.
  return { category: "OTHER", response: "Hello!" };
}

createServer((request, response) => {
  let body = "";
  request.on("data", (chunk) => (body += chunk));
  request.on("end", () => {
    if (request.method !== "POST") {
      response.end("ok");
      return;
    }
    const { messages } = JSON.parse(body);
    const extraction = { language: "en", response: "Sure.", ...extract(messages.at(-1).content) };
    response.setHeader("Content-Type", "application/json");
    response.end(
      JSON.stringify({ choices: [{ message: { content: JSON.stringify(extraction) } }] }),
    );
  });
}).listen(Number(process.env.FAKE_LLM_PORT), "127.0.0.1");
