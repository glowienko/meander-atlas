import fs from "node:fs";
import path from "node:path";
import { expect, type Page } from "@playwright/test";

export interface ErrorMonitor {
  assertClean: () => void;
}

export async function assertOverlaysFitViewport(page: Page, width: number) {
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

export function attachErrorMonitor(page: Page): ErrorMonitor {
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

export async function waitForMapReady(page: Page) {
  const mapContainer = page.getByTestId("atlas-map-canvas");
  await expect(mapContainer).toHaveAttribute("data-map-loaded", "true", { timeout: 25_000 });
  await expect(mapContainer).toHaveAttribute("data-style-loaded", "true", { timeout: 25_000 });
  return mapContainer;
}

export async function captureProof(page: Page, fileName: string): Promise<void> {
  const proofDir = path.resolve(process.cwd(), "../artifacts/proof");
  fs.mkdirSync(proofDir, { recursive: true });
  const proofPath = path.join(proofDir, fileName);
  await page.screenshot({ path: proofPath, fullPage: false });
  expect(fs.statSync(proofPath).size).toBeGreaterThan(5_000);
}
