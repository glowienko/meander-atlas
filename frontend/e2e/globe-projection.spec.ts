import { expect, test } from "@playwright/test";
import {
  assertOverlaysFitViewport,
  attachErrorMonitor,
  captureProof,
  waitForMapReady,
} from "./helpers";

test.describe
  .serial("Globe projection and boundary journeys", () => {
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

      await captureProof(page, "phase0-globe.png");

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
  });
