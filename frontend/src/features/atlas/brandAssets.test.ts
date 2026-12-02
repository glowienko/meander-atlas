import fs from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

const PNG_SIGNATURE_HEX = "89504e470d0a1a0a";
const MAX_ASSET_BYTES = 500_000;
const BRAND_ASSETS = [
  { file: "logo-mark.png", width: 256, height: 256 },
  { file: "logo-lockup.png", width: 560, height: 593 },
  { file: "favicon-32x32.png", width: 32, height: 32 },
  { file: "apple-touch-icon.png", width: 180, height: 180 },
] as const;

function repoPath(...segments: string[]): string {
  return path.resolve(process.cwd(), "..", ...segments);
}

function publicAsset(file: string): Buffer {
  return fs.readFileSync(path.join(process.cwd(), "public", file));
}

describe("brand asset integrity", () => {
  it("ships canonical PNGs with stable dimensions inside the size budget", () => {
    for (const asset of BRAND_ASSETS) {
      const png = publicAsset(asset.file);
      expect(png.subarray(0, 8).toString("hex"), asset.file).toBe(PNG_SIGNATURE_HEX);
      expect(png.readUInt32BE(16), `${asset.file} width`).toBe(asset.width);
      expect(png.readUInt32BE(20), `${asset.file} height`).toBe(asset.height);
      expect(png.byteLength, `${asset.file} size`).toBeLessThan(MAX_ASSET_BYTES);
    }
  });

  it("references only the canonical public assets from the shell", () => {
    const indexHtml = fs.readFileSync(path.join(process.cwd(), "index.html"), "utf8");
    expect(indexHtml).toContain('href="/favicon-32x32.png"');
    expect(indexHtml).toContain('href="/logo-mark.png"');
    expect(indexHtml).toContain('href="/apple-touch-icon.png"');
  });

  it("keeps the README lockup and dark variant aligned with the public asset", () => {
    const readme = fs.readFileSync(repoPath("README.md"), "utf8");
    expect(readme).toContain("frontend/public/logo-lockup.png");
    expect(readme).toContain("docs/assets/logo-lockup-dark.png");

    const darkLockup = fs.readFileSync(repoPath("docs/assets/logo-lockup-dark.png"));
    expect(darkLockup.subarray(0, 8).toString("hex")).toBe(PNG_SIGNATURE_HEX);
    expect(darkLockup.readUInt32BE(16)).toBe(560);
    expect(darkLockup.readUInt32BE(20)).toBe(593);
    expect(darkLockup.byteLength).toBeLessThan(MAX_ASSET_BYTES);
  });
});
