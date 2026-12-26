import { expect, test } from "@playwright/test";
import {
  assertOverlaysFitViewport,
  attachErrorMonitor,
  captureProof,
  waitForMapReady,
} from "./helpers";

function normalizedBasePath(): string {
  const raw = process.env.VITE_BASE_PATH?.trim() ?? "/";
  const inner = raw.replace(/^\/+|\/+$/g, "");
  return inner.length === 0 ? "/" : `/${inner}/`;
}

test("runs the static demo showcase end to end with zero backend requests", async ({ page }) => {
  const monitor = attachErrorMonitor(page);
  const apiRequests: string[] = [];
  let regionsResponseStatus = 0;
  let regionsResponseValid = false;
  page.on("request", (req) => {
    const pathname = new URL(req.url()).pathname;
    if (pathname.startsWith("/api/") || pathname.includes("/api/v1/")) {
      apiRequests.push(`${req.method()} ${req.url()}`);
    }
  });
  page.on("response", async (res) => {
    const pathname = new URL(res.url()).pathname;
    if (pathname.endsWith("/demo/regions-demo.geojson")) {
      regionsResponseStatus = res.status();
      if (res.ok()) {
        try {
          const payload = (await res.json()) as { type?: unknown; features?: unknown };
          regionsResponseValid =
            payload.type === "FeatureCollection" && Array.isArray(payload.features);
        } catch {
          regionsResponseValid = false;
        }
      }
    }
  });

  await page.goto(normalizedBasePath(), { waitUntil: "domcontentloaded" });
  const mapContainer = await waitForMapReady(page);
  await expect(mapContainer).toHaveAttribute("data-projection", "globe");
  await expect.poll(() => regionsResponseStatus, { timeout: 15_000 }).toBe(200);
  await expect.poll(() => regionsResponseValid, { timeout: 15_000 }).toBe(true);

  const demoPill = page.getByTestId("demo-mode-pill");
  await expect(demoPill).toBeVisible();
  await expect(demoPill).toContainText("Interactive Demo");
  await expect(demoPill).toContainText("Changes stay in browser");
  await expect(demoPill.getByRole("link", { name: "GitHub" })).toHaveAttribute(
    "href",
    "https://github.com/glowienko/meander-atlas",
  );
  await expect(page.getByTestId("sync-local-folder-button")).toHaveCount(0);

  const countBadge = page.getByTestId("places-count-badge");
  await expect(countBadge).toContainText(/\d+ pins/, { timeout: 15_000 });
  const totalPinsText = (await countBadge.textContent()) ?? "";
  await assertOverlaysFitViewport(page, 1280);

  const omnibox = page.getByTestId("omnibox-input");
  await omnibox.click();
  await omnibox.fill("Krakow");
  await expect(page.getByTestId("omnibox-results")).toBeVisible({ timeout: 10_000 });
  const krakowCity = page
    .getByTestId("omnibox-results")
    .getByRole("option", { name: "Kraków PL", exact: true });
  await krakowCity.click();
  await expect(page.getByTestId("city-focus-pill")).toBeVisible({ timeout: 10_000 });
  await expect(page.getByTestId("city-focus-pill")).toContainText("Kraków");

  await page.getByTestId("city-open-country-button").click();
  const dossier = page.getByTestId("region-dossier-drawer");
  await expect(dossier).toBeVisible({ timeout: 15_000 });
  await expect(dossier).toContainText("Poland");
  await expect(dossier.getByTestId("dossier-country-flag")).toBeVisible();

  await omnibox.click();
  await omnibox.fill("Italy");
  await expect(page.getByTestId("omnibox-results")).toBeVisible({ timeout: 10_000 });
  const italyOption = page
    .getByTestId("omnibox-results")
    .getByRole("option", { name: "Italy IT", exact: true });
  await italyOption.click();

  await expect(dossier).toBeVisible({ timeout: 15_000 });
  await expect(dossier).toContainText("Italy");
  await expect(dossier.getByTestId("dossier-country-flag")).toBeVisible();
  await expect(dossier.getByTestId("region-completion-ring")).toBeVisible();
  await expect(mapContainer).toHaveAttribute("data-country-fill", "hidden");

  await page.getByRole("button", { name: "Street", exact: true }).click();
  await expect(mapContainer).toHaveAttribute("data-style-loaded", "true", { timeout: 15_000 });
  await expect(mapContainer).toHaveAttribute("data-country-fill", "hidden");
  await expect(mapContainer).toHaveAttribute("data-admin1-loaded", "true", { timeout: 15_000 });
  await page.getByRole("button", { name: "Atlas", exact: true }).click();
  await expect(mapContainer).toHaveAttribute("data-style-loaded", "true", { timeout: 15_000 });
  await expect(mapContainer).toHaveAttribute("data-country-fill", "hidden");
  await expect(mapContainer).toHaveAttribute("data-admin1-loaded", "true", { timeout: 15_000 });

  const romaButton = dossier.getByRole("button", { name: /Roma \(/ });
  await expect(romaButton).toBeVisible();
  await romaButton.click();
  await expect(dossier).toContainText("IT-RM", { timeout: 10_000 });

  await dossier.getByRole("button", { name: "IT", exact: true }).click();
  await expect(dossier).toContainText("Italy", { timeout: 10_000 });

  const initialSummaryText = await dossier.textContent();
  const initialMarkVisitedCount = await dossier
    .getByRole("button", { name: "Mark visited" })
    .count();
  const markVisitedButton = dossier.getByRole("button", { name: "Mark visited" }).first();
  await expect(markVisitedButton).toBeVisible();
  await markVisitedButton.click();

  const undoToast = page.getByTestId("atlas-undo-toast");
  await expect(undoToast).toBeVisible({ timeout: 10_000 });
  await expect.poll(async () => dossier.textContent()).not.toBe(initialSummaryText);

  await page.getByTestId("atlas-undo-button").click();
  await expect(undoToast).not.toBeVisible({ timeout: 10_000 });
  await expect
    .poll(async () => dossier.getByRole("button", { name: "Mark visited" }).count())
    .toBe(initialMarkVisitedCount);
  await expect.poll(async () => dossier.textContent()).toBe(initialSummaryText);

  await page.getByTestId("filter-category").click();
  await page.getByTestId("filter-category-option-LANDMARK").click();
  await page.keyboard.press("Escape");
  await expect(countBadge).not.toContainText(totalPinsText);
  const categoryCountText = (await countBadge.textContent()) ?? "";

  await page.getByTestId("filter-list").click();
  await page.getByTestId("filter-list-option-Mediterranean Classics").click();
  await page.keyboard.press("Escape");
  await expect(countBadge).not.toContainText(categoryCountText);

  await page.getByTestId("color-by-list").click();
  await expect(mapContainer).toHaveAttribute("data-color-by", "list");

  await page.getByTestId("clear-filters-button").click();
  await expect(countBadge).toContainText(totalPinsText);

  await page.getByTestId("toggle-stats-button").click();
  await expect(page.getByTestId("travel-stats-panel")).toBeVisible();
  await captureProof(page, "wave0-static-demo.png");

  await page.setViewportSize({ width: 375, height: 812 });
  await assertOverlaysFitViewport(page, 375);

  expect(apiRequests, `Unexpected backend API requests: ${apiRequests.join(", ")}`).toEqual([]);
  monitor.assertClean();
});
