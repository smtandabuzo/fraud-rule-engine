import { test, expect } from "@playwright/test";
import { readFileSync } from "node:fs";

test("synthetic password interaction", async ({ page }) => {
  const marker = process.env.PROBE_ACTION_FILE
    ? readFileSync(process.env.PROBE_ACTION_FILE, "utf8").trim()
    : process.env.PROBE_ACTION;
  if (!marker) throw new Error("Synthetic password marker is required");
  await page.setContent('<input type="password" id="password">');
  const input = page.locator("#password");
  if (process.env.PROBE_MODE === "fill") {
    await input.fill(marker);
  } else {
    await expect(input).toBeEditable();
    await input.evaluate((element, value) => {
      const setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value")?.set;
      if (!setter) throw new Error("Missing native password input setter");
      setter.call(element, value);
      element.dispatchEvent(new Event("input", { bubbles: true }));
      element.dispatchEvent(new Event("change", { bubbles: true }));
    }, marker);
  }
  expect(await input.evaluate((element, value) => (element as HTMLInputElement).value === value, marker)).toBe(true);
});
