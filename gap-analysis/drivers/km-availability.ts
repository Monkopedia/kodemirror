import { BrowserContext, Page, TestInfo } from "@playwright/test";

/**
 * Whether the Kodemirror side of the suite is expected to run (#245).
 *
 * Skiko/Compose needs WebGL, which only works headed with a display, so the documented
 * CM6-only mode is "no DISPLAY". That is the only case that may skip the Kodemirror side, and
 * it is decided up front from the environment, never inferred from a caught exception.
 * `GAP_REQUIRE_KM=1` forces the Kodemirror side on, `GAP_REQUIRE_KM=0` forces it off.
 */
export const kmExpected: boolean =
  process.env.GAP_REQUIRE_KM !== undefined
    ? process.env.GAP_REQUIRE_KM !== "0"
    : !!process.env.DISPLAY;

export const KM_READY_TIMEOUT = parseInt(
  process.env.KM_READY_TIMEOUT ?? (kmExpected ? "30000" : "5000"),
  10
);

/** Annotation recorded on every test that ran without the Kodemirror side. */
export const KM_UNAVAILABLE = "km-unavailable";

/**
 * Open the Kodemirror showcase at [url] and wait until it is ready. When the Kodemirror side is
 * not expected ([kmExpected] is false) the test is skipped. When it is expected, any failure to
 * load or become ready fails the test, with the page's console and uncaught errors attached:
 * a page that never reaches `ready` is a Kodemirror defect, not an unavailable environment.
 */
export async function openKmPage(
  context: BrowserContext,
  url: string,
  testInfo: TestInfo,
  extraReady?: (page: Page) => Promise<void>
): Promise<Page | null> {
  if (!kmExpected) {
    testInfo.annotations.push({
      type: KM_UNAVAILABLE,
      description: "no DISPLAY (set GAP_REQUIRE_KM=1 to require Kodemirror)",
    });
    // Skip rather than pass: a test that never exercised Kodemirror must not count as green.
    // The CM6-only reference is covered by the expectation-capture projects.
    testInfo.skip(true, "Kodemirror unavailable: no DISPLAY (set GAP_REQUIRE_KM=1 to require it)");
    return null;
  }
  const page = await context.newPage();
  const errors: string[] = [];
  page.on("pageerror", (e) => errors.push(`pageerror: ${e.message}`));
  page.on("console", (m) => {
    if (m.type() === "error") errors.push(`console: ${m.text()}`);
  });
  try {
    await page.goto(url, { timeout: KM_READY_TIMEOUT, waitUntil: "domcontentloaded" });
    await page.waitForFunction(
      () => {
        const km = (globalThis as any).__kodemirror;
        return km && km.ready === true && km.state !== null;
      },
      undefined,
      { timeout: KM_READY_TIMEOUT }
    );
    if (extraReady) await extraReady(page);
  } catch (e) {
    await page.close().catch(() => {});
    throw new Error(
      `Kodemirror was expected (DISPLAY or GAP_REQUIRE_KM set) but ${url} did not become ` +
        `ready: ${(e as Error).message}\n${errors.join("\n")}`
    );
  }
  return page;
}
