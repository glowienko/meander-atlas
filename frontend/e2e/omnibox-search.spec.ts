import { expect, test } from "@playwright/test";
import { attachErrorMonitor, captureProof, waitForMapReady } from "./helpers";

test.describe
  .serial("Omnibox search journeys", () => {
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

      await captureProof(page, "v016-slice5-omnibox.png");

      monitor.assertClean();
    });
  });
