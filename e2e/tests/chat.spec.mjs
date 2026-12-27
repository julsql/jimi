import { expect, test } from "@playwright/test";
import { API_URL } from "../playwright.config.mjs";

test("creates, then edits and deletes only after confirmation", async ({ page, request }) => {
  await page.goto("/home");
  const input = page.getByPlaceholder("Message Jimi…");
  await expect(input).toBeEditable({ timeout: 30_000 });

  const send = async (message) => {
    await input.fill(message);
    await page.getByRole("button", { name: "Send message" }).click();
  };
  const userId = await page.evaluate(() => localStorage.getItem("jimi.userId"));
  const events = async () => {
    const response = await request.get(`${API_URL}/e2e/events`, { params: { userId } });
    return (await response.json()).map(({ title, start }) => `${title} ${start.slice(11)}`);
  };
  const confirm = page.getByRole("button", { name: "Confirm" });
  const cancel = page.getByRole("button", { name: "Cancel" });

  await send("Add Team sync next week at 3pm");
  await expect(page.getByText("Added Team sync.")).toBeVisible();
  expect(await events()).toEqual(["Team sync 15:00"]);

  await send("Move Team sync to 5pm");
  await expect(page.getByText('Update "Team sync"')).toBeVisible();
  expect(await events()).toEqual(["Team sync 15:00"]);
  await confirm.click();
  await expect(page.getByText("your calendar is updated")).toBeVisible();
  expect(await events()).toEqual(["Team sync 17:00"]);

  await send("Delete Team sync");
  await expect(page.getByText('Delete "Team sync"')).toBeVisible();
  await cancel.click();
  await expect(page.getByText("I won't make any changes")).toBeVisible();
  expect(await events()).toEqual(["Team sync 17:00"]);

  await send("Delete Team sync");
  await expect(confirm).toBeVisible();
  expect(await events()).toEqual(["Team sync 17:00"]);
  await confirm.click();
  await expect(page.getByText("I've removed it")).toBeVisible();
  expect(await events()).toEqual([]);
});
