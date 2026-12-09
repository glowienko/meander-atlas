import { expect, test } from "@playwright/test";
import { attachErrorMonitor, captureProof, waitForMapReady } from "./helpers";

test.describe
  .serial("Filter and list journeys", () => {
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

      await captureProof(page, "v016-slice3-stats.png");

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

      await captureProof(page, "v016-slice4b-map-colors.png");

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
