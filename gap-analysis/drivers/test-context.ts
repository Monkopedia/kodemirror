import { test as base } from "@playwright/test";
import { CM6Driver } from "./cm6-driver";
import { KodemirrorDriver } from "./kodemirror-driver";
import { EditorDriver } from "./types";
import * as path from "path";
import { openKmPage } from "./km-availability";

export interface GapTestFixtures {
  cm6: EditorDriver;
  km: EditorDriver | null;
}

const cm6FixturePath = path.join(__dirname, "..", "fixtures", "cm6-test.html");

export const test = base.extend<GapTestFixtures>({
  cm6: async ({ context }, use) => {
    await context.grantPermissions(["clipboard-read", "clipboard-write"]);
    const page = await context.newPage();
    await page.goto(`file://${cm6FixturePath}`);
    const driver = new CM6Driver(page);
    await driver.waitForReady();
    await driver.focus();
    await use(driver);
    await page.close();
  },

  km: async ({ context }, use, testInfo) => {
    // Null only when Kodemirror is not expected (no DISPLAY); otherwise a failure to load
    // fails the test instead of turning into a green skip (#245).
    await context.grantPermissions(["clipboard-read", "clipboard-write"]);
    const page = await openKmPage(context, "http://localhost:8081/?test=true", testInfo);
    await use(page ? new KodemirrorDriver(page) : null);
    if (page) await page.close().catch(() => {});
  },
});

export { expect } from "@playwright/test";
