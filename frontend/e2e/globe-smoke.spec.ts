import fs from "node:fs";
import path from "node:path";
import { expect, type Page, test } from "@playwright/test";

interface ErrorMonitor {
  assertClean: () => void;
}

async function assertOverlaysFitViewport(page: Page, width: number) {
  const headerBox = await page.locator("header").boundingBox();
  expect(headerBox).not.toBeNull();
  expect(headerBox?.x ?? -1).toBeGreaterThanOrEqual(0);
  expect((headerBox?.x ?? 0) + (headerBox?.width ?? 0)).toBeLessThanOrEqual(width + 1);
  const filterBarBox = await page.getByTestId("atlas-filter-bar").boundingBox();
  expect(filterBarBox).not.toBeNull();
  expect(filterBarBox?.x ?? -1).toBeGreaterThanOrEqual(0);
  expect((filterBarBox?.x ?? 0) + (filterBarBox?.width ?? 0)).toBeLessThanOrEqual(width + 1);
  if (width >= 1280) {
    expect(filterBarBox?.height ?? Number.POSITIVE_INFINITY).toBeLessThan(48);
  }
  await expect(page.getByTestId("filter-list")).toBeVisible();
  await expect(page.getByTestId("color-by-toggle")).toContainText("Color pins by");
  if (width < 640) {
    await expect(page.getByTestId("brand-logo-button")).not.toBeVisible();
  }
}

function attachErrorMonitor(page: Page): ErrorMonitor {
  const consoleErrors: string[] = [];
  const pageErrors: string[] = [];
  const failedRequests: string[] = [];
  const errorResponses: string[] = [];

  page.on("console", (msg) => {
    if (msg.type() === "error") {
      consoleErrors.push(msg.text());
    }
  });
  page.on("pageerror", (err) => {
    pageErrors.push(err.message);
  });
  page.on("requestfailed", (req) => {
    const errorText = req.failure()?.errorText ?? "failed";
    const isAbortedTile =
      errorText === "net::ERR_ABORTED" &&
      (req.url().includes(".pbf") ||
        req.url().includes(".mvt") ||
        req.url().startsWith("https://tiles.openfreemap.org/"));
    if (!isAbortedTile) {
      failedRequests.push(`${req.method()} ${req.url()} (${errorText})`);
    }
  });
  page.on("response", (res) => {
    if (res.status() >= 400) {
      errorResponses.push(`${res.status()} ${res.url()}`);
    }
  });

  return {
    assertClean: () => {
      expect(consoleErrors, `Console errors: ${consoleErrors.join("; ")}`).toEqual([]);
      expect(pageErrors, `Page errors: ${pageErrors.join("; ")}`).toEqual([]);
      expect(failedRequests, `Failed requests: ${failedRequests.join("; ")}`).toEqual([]);
      expect(errorResponses, `HTTP >=400 responses: ${errorResponses.join("; ")}`).toEqual([]);
    },
  };
}

async function waitForMapReady(page: Page) {
  const mapContainer = page.getByTestId("atlas-map-canvas");
  await expect(mapContainer).toHaveAttribute("data-map-loaded", "true", { timeout: 25_000 });
  await expect(mapContainer).toHaveAttribute("data-style-loaded", "true", { timeout: 25_000 });
  return mapContainer;
}

test.describe
  .serial("MeanderAtlas deterministic E2E journeys", () => {
    test("syncs local folder, renders passive enrichment UX, toggles basemap and projection, and captures visual proof", async ({
      page,
      request,
    }) => {
      const monitor = attachErrorMonitor(page);

      for (const assetPath of ["/logo-mark.png", "/favicon-32x32.png", "/apple-touch-icon.png"]) {
        const assetRes = await request.get(assetPath);
        expect(assetRes.status(), `Static asset ${assetPath}`).toBe(200);
        expect(assetRes.headers()["content-type"]).toContain("image/png");
      }

      await page.goto("/#slice4-proof", { waitUntil: "domcontentloaded" });
      await expect(page.getByTestId("atlas-health-status")).toContainText("UP · PostGIS 3.", {
        timeout: 15_000,
      });

      const mapContainer = await waitForMapReady(page);
      await expect(mapContainer).toHaveAttribute("data-projection", "globe");
      await expect(mapContainer).toHaveAttribute("data-basemap", "atlas");
      await expect(page.getByTestId("places-count-badge")).toContainText("0 pins");
      await expect(page.locator('link[rel="icon"][sizes="32x32"]')).toHaveAttribute(
        "href",
        "/favicon-32x32.png",
      );
      await expect(page.locator('link[rel="apple-touch-icon"]')).toHaveAttribute(
        "href",
        "/apple-touch-icon.png",
      );
      const brandLogoButton = page.getByTestId("brand-logo-button");
      await expect(brandLogoButton).toBeVisible();
      const brandLogoImg = brandLogoButton.locator("img");
      await expect(brandLogoImg).toHaveJSProperty("complete", true);
      await expect
        .poll(() =>
          brandLogoImg.evaluate((el) =>
            Number((el as { naturalWidth?: number }).naturalWidth ?? 0),
          ),
        )
        .toBe(256);

      await page.getByTestId("sync-local-folder-button").click();
      await expect(page.getByTestId("atlas-undo-toast")).toContainText(
        "Synced 5 new, 2 merged · 20 awaiting coordinates",
        { timeout: 15_000 },
      );
      await expect(page.getByTestId("places-count-badge")).toContainText("5 pins", {
        timeout: 15_000,
      });

      await page.getByTestId("toggle-stats-button").click();
      await expect(page.getByTestId("travel-stats-panel")).toBeVisible();
      await expect(page).toHaveURL(/stats=1/);
      await expect(page).toHaveURL(/#slice4-proof$/);

      const importBadge = page.getByTestId("import-status-badge");
      await expect(importBadge).toContainText("5 mapped");
      await expect(importBadge).toContainText("20 awaiting coordinates");
      await expect(importBadge).not.toContainText("Accounts:");
      const indicator = page.getByTestId("enrichment-status-indicator");
      await expect(indicator).toContainText("left");
      await expect(indicator).toHaveAttribute("title", /OpenStreetMap and Wikimedia/);
      await expect(page.getByTestId("materialize-offline-button")).toHaveCount(0);
      await expect(page.getByTestId("enrich-batch-button")).toHaveCount(0);
      await expect(page.getByTestId("enrich-all-button")).toHaveCount(0);

      await page.getByTestId("filter-status").selectOption("VISITED");
      await expect(page).toHaveURL(/status=VISITED/);
      await expect(page.getByTestId("places-count-badge")).toContainText("5 pins");

      const canvas = page.locator(".maplibregl-canvas");
      await expect(canvas).toBeVisible();
      const bounds = await canvas.boundingBox();
      expect(bounds?.width ?? 0).toBeGreaterThan(400);
      expect(bounds?.height ?? 0).toBeGreaterThan(300);

      const proofDir = path.resolve(process.cwd(), "../artifacts/proof");
      fs.mkdirSync(proofDir, { recursive: true });
      const proofPath = path.join(proofDir, "phase0-globe.png");
      await page.screenshot({ path: proofPath, fullPage: false });
      expect(fs.statSync(proofPath).size).toBeGreaterThan(5_000);

      await page.getByTestId("clear-filters-button").click();
      await expect(page).not.toHaveURL(/status=/);

      await page.getByRole("button", { name: "2D Map" }).click();
      await expect(page).toHaveURL(/view=map/);
      await expect(mapContainer).toHaveAttribute("data-projection", "mercator");

      await page.getByRole("button", { name: "Street" }).click();
      await expect(page).toHaveURL(/basemap=street/);
      await expect(mapContainer).toHaveAttribute("data-basemap", "street");
      await expect(mapContainer).toHaveAttribute("data-style-loaded", "true", { timeout: 25_000 });

      await page.getByRole("button", { name: "Atlas", exact: true }).click();
      await expect(page).not.toHaveURL(/basemap=street/);
      await expect(mapContainer).toHaveAttribute("data-basemap", "atlas");
      await expect(mapContainer).toHaveAttribute("data-style-loaded", "true", { timeout: 25_000 });

      await page.getByRole("button", { name: "Globe" }).click();
      await expect(page).not.toHaveURL(/view=map/);
      await expect(mapContainer).toHaveAttribute("data-projection", "globe");

      await page.getByTestId("map-legend-toggle").click();
      await expect(page.getByTestId("map-legend-popover")).toBeVisible();
      await page.getByRole("button", { name: "Close map legend" }).click();
      await expect(page.getByTestId("map-legend-popover")).not.toBeVisible();

      monitor.assertClean();
    });

    test("handles Northern, Southern, polar Antarctica (-90), and multi-polygon overseas countries with 0 HTTP 500 tiles and working view resets", async ({
      page,
      request,
    }) => {
      const monitor = attachErrorMonitor(page);

      for (const tilePath of [
        "/api/v1/atlas/tiles/regions/COUNTRY/0/0/0.mvt",
        "/api/v1/atlas/tiles/regions/COUNTRY/1/0/0.mvt",
        "/api/v1/atlas/tiles/regions/COUNTRY/1/1/0.mvt",
        "/api/v1/atlas/tiles/regions/COUNTRY/1/0/1.mvt",
        "/api/v1/atlas/tiles/regions/COUNTRY/1/1/1.mvt",
      ]) {
        const response = await request.get(tilePath);
        expect(response.status(), `MVT tile ${tilePath}`).toBe(200);
      }

      const franceRes = await request.get("/api/v1/atlas/regions/COUNTRY/FR");
      expect(franceRes.status()).toBe(200);
      const franceDossier = (await franceRes.json()) as {
        region: { minLng: number; maxLng: number; minLat: number; maxLat: number };
      };
      expect(franceDossier.region.minLng).toBeGreaterThan(-10);
      expect(franceDossier.region.maxLng).toBeLessThan(15);

      await page.goto("/?region=PL&regionLevel=COUNTRY", { waitUntil: "domcontentloaded" });
      const mapContainer = await waitForMapReady(page);
      const dossier = page.getByTestId("region-dossier-drawer");
      await expect(dossier).toContainText("Poland", { timeout: 15_000 });
      await expect
        .poll(async () => Number((await mapContainer.getAttribute("data-zoom")) ?? "0"), {
          timeout: 10_000,
        })
        .toBeGreaterThan(3);

      await page.getByTestId("reset-view-button").click();
      await expect(dossier).not.toBeVisible();
      await expect(page).not.toHaveURL(/region=/);
      await expect
        .poll(async () => Number((await mapContainer.getAttribute("data-zoom")) ?? "99"), {
          timeout: 10_000,
        })
        .toBeLessThan(2.5);

      for (const [code, label] of [
        ["FR", "France"],
        ["AU", "Australia"],
        ["AQ", "Antarctica"],
      ] as const) {
        await page.goto(`/?region=${code}&regionLevel=COUNTRY`, { waitUntil: "domcontentloaded" });
        await waitForMapReady(page);
        await expect(page.getByTestId("region-dossier-drawer")).toContainText(label, {
          timeout: 15_000,
        });
      }

      await page.getByTestId("brand-reset-view-button").click();
      await expect(page.getByTestId("region-dossier-drawer")).not.toBeVisible();
      await expect(page).not.toHaveURL(/region=/);

      await page.goto("/?region=PL&regionLevel=COUNTRY", { waitUntil: "domcontentloaded" });
      await waitForMapReady(page);
      await expect(page.getByTestId("region-dossier-drawer")).toContainText("Poland", {
        timeout: 15_000,
      });
      await expect
        .poll(async () => Number((await mapContainer.getAttribute("data-zoom")) ?? "0"), {
          timeout: 10_000,
        })
        .toBeGreaterThan(3);

      await page.getByTestId("brand-logo-button").click();
      await expect(page.getByTestId("region-dossier-drawer")).not.toBeVisible();
      await expect(page).not.toHaveURL(/region=/);
      await expect
        .poll(async () => Number((await mapContainer.getAttribute("data-zoom")) ?? "99"), {
          timeout: 10_000,
        })
        .toBeLessThan(2.5);

      for (const width of [375, 320, 1280]) {
        await page.setViewportSize({ width, height: 800 });
        await assertOverlaysFitViewport(page, width);
      }
      await page.setViewportSize({ width: 1280, height: 800 });

      monitor.assertClean();
    });

    test("persists manual category editing across reload and filters dossier pins", async ({
      page,
    }) => {
      const monitor = attachErrorMonitor(page);

      await page.goto("/?region=PL&regionLevel=COUNTRY&status=UNVISITED", {
        waitUntil: "domcontentloaded",
      });
      await waitForMapReady(page);

      const dossier = page.getByTestId("region-dossier-drawer");
      await expect(dossier).toContainText("Poland", { timeout: 15_000 });
      await expect(dossier).toContainText("Wawel Royal Castle");
      await expect(dossier.getByTestId("dossier-filter-notice")).toContainText("Map filter active");

      await dossier.getByRole("button", { name: "Wawel Royal Castle" }).click();
      const detailCard = page.getByTestId("place-detail-card");
      await expect(detailCard).toBeVisible();

      const categorySelect = detailCard.getByTestId("place-category-select");
      await categorySelect.selectOption("GROCERIES");
      await expect(page.getByTestId("atlas-undo-toast")).toContainText("Groceries & Markets");
      await expect(detailCard.getByTestId("place-category-manual-badge")).toHaveText("Manual");

      await page.reload({ waitUntil: "domcontentloaded" });
      await waitForMapReady(page);

      await page.getByTestId("clear-filters-button").click();
      const categoryFilter = page.getByTestId("filter-category");
      await categoryFilter.click();
      await expect(categoryFilter).toHaveAttribute("aria-expanded", "true");
      await page.getByTestId("filter-category-option-GROCERIES").click();
      await expect(page).toHaveURL(/category=GROCERIES/);
      await expect(page.getByTestId("places-count-badge")).toContainText("1 pins");

      const categoryCount = async (value: string) => {
        const count = page
          .getByTestId(`filter-category-option-${value}`)
          .locator("span.tabular-nums");
        return (await count.count()) === 0 ? 0 : Number(await count.textContent());
      };
      const groceriesPins = await categoryCount("GROCERIES");
      const landmarkPins = await categoryCount("LANDMARK");
      expect(groceriesPins).toBeGreaterThan(0);
      expect(landmarkPins).toBeGreaterThan(0);
      await page.getByTestId("filter-category-option-LANDMARK").click();
      await expect(categoryFilter).toHaveText("Groceries & Markets +1");
      await expect(categoryFilter).toHaveAttribute(
        "aria-label",
        "Filter by category: Groceries & Markets, Landmarks",
      );
      await expect(page).toHaveURL(/category=GROCERIES/);
      await expect(page).toHaveURL(/category=LANDMARK/);
      await expect(page.getByTestId("places-count-badge")).toHaveText(
        `${groceriesPins + landmarkPins} pins`,
      );
      await page.keyboard.press("Escape");
      await expect(categoryFilter).toHaveAttribute("aria-expanded", "false");

      await page
        .getByTestId("region-dossier-drawer")
        .getByRole("button", { name: "Wawel Royal Castle" })
        .click();
      await expect(page.getByTestId("place-category-select")).toHaveValue("GROCERIES");
      await expect(page.getByTestId("place-category-manual-badge")).toHaveText("Manual");

      await page.getByTestId("place-category-select").selectOption("LANDMARK");
      await expect(page.getByTestId("atlas-undo-toast")).toContainText("Landmarks");

      await categoryFilter.click();
      const proofDir = path.resolve(process.cwd(), "../artifacts/proof");
      fs.mkdirSync(proofDir, { recursive: true });
      const sliceProofPath = path.join(proofDir, "v016-slice4-filters.png");
      await page.screenshot({ path: sliceProofPath, fullPage: false });
      expect(fs.statSync(sliceProofPath).size).toBeGreaterThan(5_000);

      await page.getByTestId("filter-category-clear").click();
      await expect(page).not.toHaveURL(/category=/);

      monitor.assertClean();
    });

    test("shows the visit source and persists an editable personal note", async ({ page }) => {
      const monitor = attachErrorMonitor(page);

      await page.goto("/?region=PL&regionLevel=COUNTRY", { waitUntil: "domcontentloaded" });
      const mapContainer = await waitForMapReady(page);

      const dossier = page.getByTestId("region-dossier-drawer");
      await expect(dossier).toContainText("Poland", { timeout: 15_000 });
      await expect(dossier).toContainText("Select region (");
      await expect(mapContainer).toHaveAttribute("data-country-fill", "hidden");
      await expect(dossier.getByRole("button", { name: /Małopolskie/ })).toBeVisible();

      const proofDir = path.resolve(process.cwd(), "../artifacts/proof");
      fs.mkdirSync(proofDir, { recursive: true });
      await page.screenshot({ path: path.join(proofDir, "v016-slice2-admin1.png") });

      await dossier.getByRole("button", { name: /Małopolskie/ }).click();
      await expect(page).toHaveURL(/region=PL-12/);
      await expect(dossier).toContainText("Małopolskie", { timeout: 15_000 });

      await page.goto("/?region=PL&regionLevel=COUNTRY", { waitUntil: "domcontentloaded" });
      await waitForMapReady(page);
      await dossier.getByRole("button", { name: "Wawel Royal Castle" }).click();
      const detailCard = page.getByTestId("place-detail-card");
      await expect(detailCard).toBeVisible();
      await expect(detailCard.getByTestId("place-visit-status")).toContainText("Visited · Review");

      const reviewBlock = detailCard.getByTestId("place-review-block");
      await expect(reviewBlock).toBeVisible();
      await expect(reviewBlock).toContainText("Moje opinie z Google Maps o tym miejscu");
      await expect(reviewBlock.getByTestId("place-review-quote")).toContainText(
        "Synthetic public landmark review.",
      );
      await expect(
        detailCard.getByRole("button", { name: "Remove from Moje opinie z Google Maps" }),
      ).toHaveCount(0);
      const listsCleanupProof = path.join(proofDir, "v016-lists-cleanup.png");
      await page.screenshot({ path: listsCleanupProof, fullPage: false });
      expect(fs.statSync(listsCleanupProof).size).toBeGreaterThan(5_000);

      const noteText = "Return for the courtyard at dusk.";
      await detailCard.getByTestId("place-note-input").fill(noteText);
      await detailCard.getByTestId("place-note-save-button").click();
      await expect(page.getByTestId("atlas-undo-toast")).toContainText(
        "Saved note for Wawel Royal Castle",
      );

      await page.screenshot({ path: path.join(proofDir, "v016-slice2-note.png") });

      await page.reload({ waitUntil: "domcontentloaded" });
      await waitForMapReady(page);
      await page
        .getByTestId("region-dossier-drawer")
        .getByRole("button", { name: "Wawel Royal Castle" })
        .click();
      await expect(page.getByTestId("place-note-input")).toHaveValue(noteText);

      await page.getByTestId("toggle-stats-button").click();
      await expect(page.getByTestId("travel-stats-panel")).toContainText("Regions visited");

      monitor.assertClean();
    });

    test("supports drag-box area selection, bulk visit and undo, custom list creation, and single-place list move", async ({
      page,
    }) => {
      const monitor = attachErrorMonitor(page);

      await page.goto("/?view=map&region=PL&regionLevel=COUNTRY", {
        waitUntil: "domcontentloaded",
      });
      const mapContainer = await waitForMapReady(page);
      await expect(page.getByTestId("region-dossier-drawer")).toContainText("Poland", {
        timeout: 15_000,
      });
      await expect
        .poll(async () => Number((await mapContainer.getAttribute("data-zoom")) ?? "0"), {
          timeout: 10_000,
        })
        .toBeGreaterThan(3);

      await page
        .getByTestId("region-dossier-drawer")
        .getByRole("button", { name: "Wawel Royal Castle" })
        .click();
      const detailCard = page.getByTestId("place-detail-card");
      await expect(detailCard).toBeVisible();
      await detailCard.getByRole("button", { name: "Mark Unvisited" }).click();
      await expect(detailCard.getByRole("button", { name: "Mark Visited" })).toBeVisible();
      await detailCard.getByRole("button", { name: "Close place details" }).click();
      await page
        .getByTestId("region-dossier-drawer")
        .getByRole("button", { name: "Close region dossier" })
        .click();

      await page.getByTestId("select-area-button").click();
      await expect(page.getByTestId("select-area-button")).toHaveAttribute("aria-pressed", "true");

      const canvas = page.locator(".maplibregl-canvas");
      const box = await canvas.boundingBox();
      expect(box).not.toBeNull();
      const startX = (box?.x ?? 0) + 120;
      const startY = (box?.y ?? 0) + 160;
      const endX = (box?.x ?? 0) + (box?.width ?? 900) - 120;
      const endY = (box?.y ?? 0) + (box?.height ?? 600) - 120;

      await page.mouse.move(startX, startY);
      await page.mouse.down();
      await page.mouse.move(endX, endY, { steps: 6 });
      await expect(page.getByTestId("area-selection-box")).toBeVisible();
      await page.mouse.up();

      const bulkDialog = page.getByTestId("bulk-visit-dialog");
      await expect(bulkDialog).toBeVisible({ timeout: 10_000 });
      await bulkDialog.getByTestId("confirm-bulk-visit-button").click();
      await expect(page.getByTestId("atlas-undo-toast")).toContainText("Marked 1 place as visited");
      await page.getByTestId("atlas-undo-button").click();

      await page.getByTestId("select-area-button").click();
      await page.mouse.move(startX, startY);
      await page.mouse.down();
      await page.mouse.move(endX, endY, { steps: 6 });
      await page.mouse.up();
      await expect(bulkDialog).toBeVisible({ timeout: 10_000 });

      await bulkDialog.getByTestId("bulk-list-new-name").fill("E2E Roadtrip");
      await bulkDialog.getByTestId("bulk-list-apply-button").click();
      await expect(page.getByTestId("atlas-undo-toast")).toContainText("E2E Roadtrip");
      await expect(bulkDialog).not.toBeVisible();

      const listFilter = page.getByTestId("filter-list");
      await listFilter.click();
      const roadtripOption = page.getByTestId("filter-list-option-E2E Roadtrip");
      await expect(roadtripOption).toContainText("1", { timeout: 10_000 });
      await roadtripOption.click();
      await expect(page).toHaveURL(/list=E2E\+Roadtrip/);
      await expect(page.getByTestId("places-count-badge")).toContainText("1 pins");

      const polishList = page.getByTestId("filter-list-option-Chcę odwiedzić");
      const polishCount = Number(await polishList.locator("span.tabular-nums").textContent());
      await polishList.click();
      await expect(page.getByTestId("filter-list")).toHaveText("E2E Roadtrip +1");
      await expect(page.getByTestId("filter-list")).toHaveAttribute(
        "aria-label",
        "Filter by list: E2E Roadtrip, Chcę odwiedzić",
      );
      await expect
        .poll(async () => new URL(page.url()).searchParams.getAll("list").sort())
        .toEqual(["Chcę odwiedzić", "E2E Roadtrip"]);
      await expect(page.getByTestId("places-count-badge")).toHaveText(`${polishCount} pins`);
      await page.keyboard.press("Escape");

      await page.goto(
        "/?region=PL&regionLevel=COUNTRY&list=Chc%C4%99+odwiedzi%C4%87&account=legacy",
        { waitUntil: "domcontentloaded" },
      );
      await waitForMapReady(page);
      await expect(page).not.toHaveURL(/account=/);
      const legacyAccountCount = await page.getByTestId("places-count-badge").textContent();
      await page.goto("/?region=PL&regionLevel=COUNTRY&list=Chc%C4%99+odwiedzi%C4%87", {
        waitUntil: "domcontentloaded",
      });
      await waitForMapReady(page);
      await expect(page.getByTestId("places-count-badge")).toHaveText(legacyAccountCount ?? "");
      await expect(page.getByTestId("places-count-badge")).not.toHaveText("0 pins");

      await page.goto("/?region=PL&regionLevel=COUNTRY", { waitUntil: "domcontentloaded" });
      await waitForMapReady(page);
      await page
        .getByTestId("region-dossier-drawer")
        .getByRole("button", { name: "Wawel Royal Castle" })
        .click();
      await page.getByTestId("place-list-new-name").fill("E2E Moved List");
      await page.getByTestId("place-list-move-button").click();
      await expect(page.getByTestId("atlas-undo-toast")).toContainText(
        "Updated lists for Wawel Royal Castle",
      );

      await page.reload({ waitUntil: "domcontentloaded" });
      await waitForMapReady(page);
      await page.getByTestId("filter-list").click();
      await expect(page.getByTestId("filter-list-option-E2E Moved List")).toBeVisible({
        timeout: 10_000,
      });

      monitor.assertClean();
    });

    test("shows bundled country flags in the dossier and stats with Earth land percentage", async ({
      page,
    }) => {
      const monitor = attachErrorMonitor(page);

      await page.goto("/?region=PL&regionLevel=COUNTRY", { waitUntil: "domcontentloaded" });
      await waitForMapReady(page);

      const dossier = page.getByTestId("region-dossier-drawer");
      await expect(dossier).toContainText("Poland", { timeout: 15_000 });
      const dossierFlag = dossier.getByTestId("dossier-country-flag");
      await expect(dossierFlag).toBeVisible();
      await expect(dossierFlag.locator(".fi-pl")).toBeVisible();

      await page.getByTestId("toggle-stats-button").click();
      const statsPanel = page.getByTestId("travel-stats-panel");
      await expect(statsPanel).toBeVisible();

      const earthMetric = statsPanel.getByTestId("earth-land-visited");
      await expect(earthMetric).toContainText("Earth's land visited");
      await expect(earthMetric).toContainText(/\d+\.\d{2}%/);
      await expect(earthMetric).toContainText("by region");

      const flagRow = statsPanel.getByTestId("country-flag-row");
      await expect(flagRow).toBeVisible();
      await expect(flagRow.getByTestId("continent-group-Europe")).toBeVisible();
      await expect(flagRow.getByTestId("country-flag-PL")).toBeVisible();
      await expect(
        dossier.getByRole("button", { name: /Małopolskie/ }).locator(".fi-pl"),
      ).toHaveCount(0);
      await flagRow.getByTestId("country-flag-FR").click();
      await expect(dossier).toContainText("France", { timeout: 15_000 });

      const proofDir = path.resolve(process.cwd(), "../artifacts/proof");
      fs.mkdirSync(proofDir, { recursive: true });
      const proofPath = path.join(proofDir, "v016-slice3-stats.png");
      await page.screenshot({ path: proofPath, fullPage: false });
      expect(fs.statSync(proofPath).size).toBeGreaterThan(5_000);

      monitor.assertClean();
    });

    test("colors pins by list color, gates category icons on zoom and region selection, and persists list preferences", async ({
      page,
    }) => {
      const monitor = attachErrorMonitor(page);

      await page.goto("/?region=PL&regionLevel=COUNTRY", { waitUntil: "domcontentloaded" });
      const mapContainer = await waitForMapReady(page);
      const dossier = page.getByTestId("region-dossier-drawer");
      await expect(dossier).toContainText("Poland", { timeout: 15_000 });
      await expect(mapContainer).toHaveAttribute("data-color-by", "status");
      await expect(mapContainer).toHaveAttribute("data-icon-visibility", "hidden");
      await expect(page.getByTestId("bulk-viewport-button")).toHaveCount(0);

      await dossier.getByRole("button", { name: /Małopolskie/ }).click();
      await expect(page).toHaveURL(/region=PL-12/);
      await expect(mapContainer).toHaveAttribute("data-icon-visibility", "visible");

      await page.getByTestId("color-by-list").click();
      await expect(page).toHaveURL(/colorBy=list/);
      await expect(mapContainer).toHaveAttribute("data-color-by", "list");

      await page.getByTestId("list-preferences-button").click();
      const preferences = page.getByTestId("list-preferences-panel");
      await expect(preferences).toBeVisible();
      await page.getByLabel("Set E2E Moved List to #2E7D32").click();
      await expect(page.getByLabel("Set E2E Moved List to #2E7D32")).toHaveAttribute(
        "aria-pressed",
        "true",
      );

      await page.keyboard.press("Escape");
      await expect(preferences).not.toBeVisible();

      await page.getByTestId("filter-list").click();
      const listOption = page.getByTestId("filter-list-option-E2E Moved List");
      await expect(listOption.locator("span[aria-hidden='true']")).toHaveCSS(
        "background-color",
        "rgb(46, 125, 50)",
      );
      await page.keyboard.press("Escape");

      await page.getByTestId("map-legend-toggle").click();
      const legend = page.getByTestId("map-legend-popover");
      await expect(legend).toContainText("Lists");
      await expect(legend).toContainText("E2E Moved List");

      await page.getByTestId("list-preferences-button").click();
      await page.getByLabel("Hide E2E Moved List").click();
      await expect(page.getByLabel("Hide E2E Moved List")).toBeChecked();
      await expect(legend).not.toContainText("E2E Moved List");

      await page.getByTestId("filter-list").click();
      await expect(page.getByTestId("filter-list-option-E2E Moved List")).toHaveCount(0);

      await page.getByTestId("list-preferences-button").click();
      await page.getByLabel("Hide E2E Moved List").click();
      await expect(page.getByLabel("Hide E2E Moved List")).not.toBeChecked();
      await page.keyboard.press("Escape");
      await page.getByTestId("filter-list").click();
      await expect(page.getByTestId("filter-list-option-E2E Moved List")).toBeVisible();

      const proofDir = path.resolve(process.cwd(), "../artifacts/proof");
      fs.mkdirSync(proofDir, { recursive: true });
      const proofPath = path.join(proofDir, "v016-slice4b-map-colors.png");
      await page.screenshot({ path: proofPath, fullPage: false });
      expect(fs.statSync(proofPath).size).toBeGreaterThan(5_000);

      monitor.assertClean();
    });

    test("omnibox searches cities and saved places, flies to targets, and dismisses with Escape", async ({
      page,
    }) => {
      const monitor = attachErrorMonitor(page);

      await page.goto("/", { waitUntil: "domcontentloaded" });
      const mapContainer = await waitForMapReady(page);
      const startZoom = Number((await mapContainer.getAttribute("data-zoom")) ?? "0");

      await expect(page.getByTestId("places-count-badge")).toContainText("5 pins", {
        timeout: 15_000,
      });

      const omnibox = page.getByTestId("omnibox-input");
      await omnibox.click();
      await omnibox.fill("Krak");
      await expect(page.getByTestId("omnibox-results")).toBeVisible({ timeout: 10_000 });
      await expect(page.getByTestId("omnibox-option-0")).toContainText("Rynek Glowny Krakow");
      const krakowCityOption = page
        .getByTestId(/^omnibox-option-\d+$/)
        .filter({ hasText: "Kraków" });
      await expect(krakowCityOption).toBeVisible();
      await krakowCityOption.click();
      await page.mouse.move(0, 0);
      await expect
        .poll(async () => Number((await mapContainer.getAttribute("data-zoom")) ?? "0"), {
          timeout: 10_000,
        })
        .toBeGreaterThan(Math.max(startZoom, 8));
      await expect(page.getByTestId("region-dossier-drawer")).not.toBeVisible();

      const viewportPill = page.getByTestId("bulk-viewport-button");
      await expect(viewportPill).toBeVisible({ timeout: 10_000 });
      await expect(viewportPill).toHaveText(/Mark 1 visible as visited/);

      await omnibox.fill("Wawel");
      await expect(page.getByTestId("omnibox-option-0")).toContainText("Wawel Royal Castle", {
        timeout: 10_000,
      });
      await page.keyboard.press("Enter");
      await expect(page.getByTestId("place-detail-card")).toContainText("Wawel Royal Castle", {
        timeout: 10_000,
      });

      await omnibox.fill("Paris");
      await expect(page.getByTestId("omnibox-results")).toBeVisible({ timeout: 10_000 });
      await expect(page.getByTestId("omnibox-option-0")).toContainText("Paris");
      await expect(page.getByTestId("omnibox-option-0")).toContainText("FR");
      await expect(page.getByTestId("omnibox-option-1")).toContainText("Paris");
      await expect(page.getByTestId("omnibox-option-1")).toContainText("US");

      await page.keyboard.press("Escape");
      await expect(page.getByTestId("omnibox-results")).not.toBeVisible();

      await omnibox.click();
      await expect(page.getByTestId("omnibox-results")).toBeVisible({ timeout: 10_000 });
      await page.getByTestId("omnibox-option-0").click();
      await expect(page.getByTestId("place-detail-card")).not.toBeVisible();
      await expect(page.getByTestId("city-focus-pill")).toContainText("Paris");
      await expect(page.getByTestId("city-focus-pill")).toContainText("FR");

      await page.getByTestId("city-open-country-button").click();
      const franceDossier = page.getByTestId("region-dossier-drawer");
      await expect(franceDossier).toContainText("France", { timeout: 15_000 });
      await expect(page.getByTestId("city-focus-pill")).not.toBeVisible();

      const headerBox = await page.locator("header").boundingBox();
      const dossierBox = await franceDossier.boundingBox();
      expect(headerBox).not.toBeNull();
      expect(dossierBox).not.toBeNull();
      expect(dossierBox?.y ?? 0).toBeGreaterThanOrEqual(
        (headerBox?.y ?? 0) + (headerBox?.height ?? 0) - 2,
      );

      const proofDir = path.resolve(process.cwd(), "../artifacts/proof");
      fs.mkdirSync(proofDir, { recursive: true });
      const proofPath = path.join(proofDir, "v016-slice5-omnibox.png");
      await page.screenshot({ path: proofPath, fullPage: false });
      expect(fs.statSync(proofPath).size).toBeGreaterThan(5_000);

      monitor.assertClean();
    });

    test("merges and removes lists from the Lists panel and deletes a place from its detail card", async ({
      page,
    }) => {
      const monitor = attachErrorMonitor(page);

      await page.goto("/?region=PL&regionLevel=COUNTRY", { waitUntil: "domcontentloaded" });
      await waitForMapReady(page);
      await expect(page.getByTestId("places-count-badge")).toContainText("5 pins", {
        timeout: 15_000,
      });

      await page.getByTestId("list-preferences-button").click();
      const panel = page.getByTestId("list-preferences-panel");
      await expect(panel).toBeVisible();
      await panel.getByTestId("preference-merge-E2E Moved List").click();
      await panel.getByTestId("preference-merge-new-E2E Moved List").fill("E2E Merged List");
      await panel.getByTestId("preference-merge-submit-E2E Moved List").click();
      await expect(page.getByTestId("atlas-undo-toast")).toContainText(
        "from E2E Moved List to E2E Merged List",
        { timeout: 10_000 },
      );
      await expect(panel.getByTestId("preference-row-E2E Merged List")).toBeVisible({
        timeout: 10_000,
      });

      await panel.getByTestId("preference-delete-E2E Merged List").click();
      await panel.getByTestId("preference-delete-only-E2E Merged List").click();
      await expect(page.getByTestId("atlas-undo-toast")).toContainText(
        "Removed list E2E Merged List",
        { timeout: 10_000 },
      );
      await expect(panel.getByTestId("preference-row-E2E Merged List")).toHaveCount(0);
      await page.keyboard.press("Escape");

      await page
        .getByTestId("region-dossier-drawer")
        .getByRole("button", { name: "Wawel Royal Castle" })
        .click();
      const card = page.getByTestId("place-detail-card");
      await expect(card).toBeVisible();
      await card.getByTestId("place-delete-button").click();
      await expect(card.getByTestId("place-delete-confirm-bar")).toBeVisible();
      await card.getByTestId("place-delete-confirm").click();
      await expect(page.getByTestId("atlas-undo-toast")).toContainText(
        "Deleted Wawel Royal Castle",
        { timeout: 10_000 },
      );
      await expect(card).not.toBeVisible();
      await expect(page.getByTestId("places-count-badge")).toContainText("4 pins", {
        timeout: 10_000,
      });

      monitor.assertClean();
    });

    test("drops a list emptied by a bulk MOVE from the filter while keeping it restorable in the Lists panel", async ({
      page,
      request,
    }) => {
      const monitor = attachErrorMonitor(page);
      const sourceList = "E2E Moved Out";
      const targetList = "E2E Moved In";

      const placesResponse = await request.get("/api/v1/atlas/places");
      expect(placesResponse.ok()).toBe(true);
      const { places } = (await placesResponse.json()) as { places: { id: string }[] };
      const placeIds = places.map((place) => place.id);
      expect(placeIds.length).toBeGreaterThan(0);

      const assignResponse = await request.post("/api/v1/atlas/lists/bulk-assign", {
        data: {
          placeIds,
          targetListName: sourceList,
          listKind: "CUSTOM",
          mode: "ADD",
        },
      });
      expect(assignResponse.ok()).toBe(true);
      await page.goto(`/?list=${encodeURIComponent(sourceList)}`, {
        waitUntil: "domcontentloaded",
      });
      await waitForMapReady(page);
      await expect(page.getByTestId("filter-list")).toContainText(sourceList);
      await expect(page.getByTestId("places-count-badge")).toHaveText(`${placeIds.length} pins`, {
        timeout: 15_000,
      });

      await page.getByTestId("bulk-filtered-button").click();
      const dialog = page.getByTestId("bulk-visit-dialog");
      await expect(dialog).toBeVisible();
      await dialog.getByTestId("bulk-list-mode-move").click();
      await dialog.getByTestId("bulk-list-new-name").fill(targetList);
      await dialog.getByTestId("bulk-list-apply-button").click();
      await expect(page.getByTestId("atlas-undo-toast")).toContainText(
        `Moved ${placeIds.length} places to ${targetList}`,
        { timeout: 10_000 },
      );

      await expect(page.getByTestId("filter-list")).toContainText("All lists", {
        timeout: 10_000,
      });
      await expect.poll(async () => new URL(page.url()).searchParams.getAll("list")).toEqual([]);
      await page.getByTestId("filter-list").click();
      await expect(page.getByTestId("filter-list-popover")).toBeVisible();
      await expect(page.getByTestId(`filter-list-option-${targetList}`)).toBeVisible();
      await expect(page.getByTestId(`filter-list-option-${sourceList}`)).toHaveCount(0);
      await page.keyboard.press("Escape");

      await page.getByTestId("list-preferences-button").click();
      const panel = page.getByTestId("list-preferences-panel");
      const sourceRow = panel.getByTestId(`preference-row-${sourceList}`);
      await expect(sourceRow).toBeVisible();
      await expect(panel.getByTestId(`preference-count-${sourceList}`)).toHaveText("0");
      await page.keyboard.press("Escape");

      for (const listName of [sourceList, targetList]) {
        const deleteResponse = await request.post("/api/v1/atlas/lists/delete", {
          data: { listName, mode: "REMOVE_LIST_ONLY" },
        });
        expect(deleteResponse.ok()).toBe(true);
      }

      monitor.assertClean();
    });
  });
