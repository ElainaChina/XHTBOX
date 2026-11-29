import fs from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";
import {
  BOT_AVATAR_PRESETS,
  defaultBotAvatarPresetId,
  detectBotAvatarPresetId,
  getBotPresetUrl,
} from "../lib/botAvatarPresets";

const BOTS_PUBLIC_DIR = path.resolve(__dirname, "../../public/bots");

describe("botAvatarPresets", () => {
  it("bundles all 12 light/dark PNGs within Host AvatarCodec limits and round-trips preset detection", () => {
    expect(BOT_AVATAR_PRESETS).toHaveLength(12);

    for (const preset of BOT_AVATAR_PRESETS) {
      for (const variant of ["aether", "astra"] as const) {
        const filePath = path.join(BOTS_PUBLIC_DIR, `${preset.id}-${variant}.png`);
        expect(fs.existsSync(filePath), `missing ${filePath}`).toBe(true);
        const bytes = fs.readFileSync(filePath);
        const dataUrl = `data:image/png;base64,${bytes.toString("base64")}`;
        // Must stay under Host AvatarCodec.MAX_AVATAR_DATA_URL_CHARS (48,000)
        expect(dataUrl.length).toBeLessThanOrEqual(48_000);
        // Exact data URL must map back to the preset ID for theme-aware rendering
        expect(detectBotAvatarPresetId(dataUrl)).toBe(preset.id);
        expect(detectBotAvatarPresetId(getBotPresetUrl(preset.id, variant === "astra"))).toBe(
          preset.id,
        );
      }
    }
  });

  it("assigns cloud preset to home bot and deterministic presets to other bots", () => {
    expect(defaultBotAvatarPresetId("Sora", true)).toBe("01-cloud");
    const first = defaultBotAvatarPresetId("Code Reviewer", false);
    const second = defaultBotAvatarPresetId("Code Reviewer", false);
    expect(first).toBe(second);
    expect(BOT_AVATAR_PRESETS.some((p) => p.id === first)).toBe(true);
    expect(detectBotAvatarPresetId("data:image/png;base64,not-a-preset")).toBeNull();
    expect(detectBotAvatarPresetId(null)).toBeNull();
  });
});
