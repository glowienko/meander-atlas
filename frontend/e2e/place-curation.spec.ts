import { expect, test } from "@playwright/test";
import { attachErrorMonitor, captureProof, waitForMapReady } from "./helpers";

test.describe
  .serial("Place curation journeys", () => {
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
      await captureProof(page, "v016-slice4-filters.png");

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

      await captureProof(page, "v016-slice2-admin1.png");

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
      await captureProof(page, "v016-lists-cleanup.png");

      const noteText = "Return for the courtyard at dusk.";
      await detailCard.getByTestId("place-note-input").fill(noteText);
      await detailCard.getByTestId("place-note-save-button").click();
      await expect(page.getByTestId("atlas-undo-toast")).toContainText(
        "Saved note for Wawel Royal Castle",
      );

      await captureProof(page, "v016-slice2-note.png");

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
  });
