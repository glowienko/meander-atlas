import { expect, test } from "@playwright/test";
import { attachErrorMonitor, waitForMapReady } from "./helpers";

test.describe
  .serial("Area selection journeys", () => {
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
  });
