import { expect, test, type Locator, type Page } from "@playwright/test";

/** The same check as ~/.claude/tools/phone_check.py: nothing wider than the phone, so no sideways scroll. */
async function expectFitsPhone(page: Page, screenName: string): Promise<void> {
  const widths = await page.evaluate(() => ({
    content: document.documentElement.scrollWidth,
    viewport: document.documentElement.clientWidth,
  }));
  expect(
    widths.content,
    `${screenName} scrolls sideways at ${String(widths.viewport)}px`,
  ).toBeLessThanOrEqual(widths.viewport);
}

/** Holds a die long enough to open the host's change sheet (long-press.ts waits 600 ms). */
async function longPress(page: Page, target: Locator): Promise<void> {
  const box = await target.boundingBox();
  if (box === null) throw new Error("The die to hold is not on screen");
  await page.mouse.move(box.x + box.width / 2, box.y + box.height / 2);
  await page.mouse.down();
  await page.waitForTimeout(900);
  await page.mouse.up();
}

const dice = (page: Page): Locator =>
  page.getByRole("region", { name: "Dice" }).getByRole("button");

async function accuse(
  page: Page,
  die: Locator,
  expected: "Changed" | "Not changed",
): Promise<void> {
  await die.click();
  await page.getByRole("button", { name: "Accuse" }).click();
  const answer = page.getByRole("alertdialog");
  await expect(answer.locator(".answer-text")).toHaveText(expected);
  await expectFitsPhone(page, `Accusation answer (${expected})`);
  await answer.click();
  await expect(answer).toBeHidden();
}

test("a modded night, played on a phone from start to summary", async ({
  page,
}) => {
  await page.goto("./");
  await page.evaluate(() => {
    localStorage.clear();
  });
  await page.reload();

  // New night: 4 dice, 1 change, 30-minute rounds, end 1:30am.
  await expect(page.getByRole("heading", { name: "New night" })).toBeVisible();
  await expectFitsPhone(page, "New night");
  await page.getByLabel("Dice", { exact: true }).fill("4");
  await page.getByLabel("Secret changes per round").fill("1");
  await page.getByLabel("Minutes per round").fill("30");
  await page.getByLabel("End time").fill("01:30");
  await page.getByRole("button", { name: "Start night" }).click();

  // Board: 4 dice and 3 rounds (12:00, 12:30, 1:00); 1:30am is the end, not a round.
  await expect(dice(page)).toHaveCount(4);
  await expect(page.getByLabel("Clock")).toContainText("3 rounds tonight");
  await expectFitsPhone(page, "Board");
  await page.getByRole("button", { name: /^Roll / }).click();
  await expect(page.getByLabel("Clock")).toContainText("round 1 of 3");

  // Change die 1 to a number it didn't roll.
  const first = dice(page).nth(0);
  await longPress(page, first);
  const sheet = page.getByRole("dialog");
  const state = await sheet.locator(".sheet-state").innerText();
  const rolled = Number(/Rolled (\d)/.exec(state)?.[1]);
  const secret = rolled === 6 ? 1 : rolled + 1;
  await expectFitsPhone(page, "Change sheet");
  await sheet
    .getByRole("button", { name: String(secret), exact: true })
    .click();
  await expect(sheet.locator(".sheet-state")).toHaveText(
    `Rolled ${String(rolled)} · shows ${String(secret)}`,
  );
  await sheet.getByRole("button", { name: "Done" }).click();
  await expect(first.locator(".die-result")).toHaveText(String(secret));

  await accuse(page, first, "Changed");
  await accuse(page, dice(page).nth(1), "Not changed");

  // Eliminate die 3.
  await dice(page).nth(2).click();
  await page.getByRole("button", { name: "Eliminate" }).click();
  await expect(dice(page).nth(2)).toHaveClass(/die-eliminated/);

  // A reload comes back to the same board.
  const boardBefore = await page.getByLabel("Dice").innerText();
  await page.reload();
  await expect(page.getByLabel("Clock")).toBeVisible();
  expect(await page.getByLabel("Dice").innerText()).toBe(boardBefore);
  await expect(dice(page).nth(2)).toHaveClass(/die-eliminated/);
  await expect(page.getByLabel("Clock")).toContainText("round 1 of 3");

  // The round log.
  await page.getByText("Menu").click();
  await page.getByRole("button", { name: "Round log" }).click();
  await expect(page.getByRole("dialog", { name: "Round log" })).toBeVisible();
  await expectFitsPhone(page, "Round log");
  await page.getByRole("button", { name: "Close" }).click();

  // The other two rounds, then End night.
  for (let round = 2; round <= 3; round += 1) {
    await page.getByRole("button", { name: /^Roll / }).click();
    await expect(page.getByLabel("Clock")).toContainText(
      `round ${String(round)} of 3`,
    );
  }
  await page.getByRole("button", { name: "End night" }).click();

  // The summary shows the change and both accusations.
  await expect(page.getByLabel("Night over")).toContainText(
    "1 secret change · 2 accusations · 1 caught a change",
  );
  await expect(
    page.getByLabel("Rounds").locator(".record-changed"),
  ).toHaveCount(1);
  const accusations = page.getByLabel("Accusations").locator("li");
  await expect(accusations).toHaveCount(2);
  await expect(accusations.nth(0)).toContainText(", Changed");
  await expect(accusations.nth(1)).toContainText(", Not changed");
  await expect(page.getByLabel("Eliminations and restores")).toContainText(
    "eliminated",
  );
  await expectFitsPhone(page, "Summary");

  // Undo brings the board back.
  await page.getByRole("button", { name: "Undo" }).click();
  await expect(page.getByRole("button", { name: "End night" })).toBeVisible();
  await expect(dice(page)).toHaveCount(4);
});
