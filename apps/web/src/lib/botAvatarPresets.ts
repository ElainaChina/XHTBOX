export type BotAvatarPresetId =
  | "01-cloud"
  | "02-star"
  | "03-house"
  | "04-moon"
  | "05-raindrop"
  | "06-flower"
  | "07-heart"
  | "08-umbrella"
  | "09-bell"
  | "10-sailboat"
  | "11-balloon"
  | "12-leaf";

export interface BotAvatarPreset {
  id: BotAvatarPresetId;
  labelZh: string;
  labelEn: string;
}

export const BOT_AVATAR_PRESETS: readonly BotAvatarPreset[] = [
  { id: "01-cloud", labelZh: "云朵", labelEn: "Cloud" },
  { id: "02-star", labelZh: "星辰", labelEn: "Star" },
  { id: "03-house", labelZh: "小屋", labelEn: "House" },
  { id: "04-moon", labelZh: "弯月", labelEn: "Moon" },
  { id: "05-raindrop", labelZh: "雨滴", labelEn: "Raindrop" },
  { id: "06-flower", labelZh: "花朵", labelEn: "Flower" },
  { id: "07-heart", labelZh: "爱心", labelEn: "Heart" },
  { id: "08-umbrella", labelZh: "小伞", labelEn: "Umbrella" },
  { id: "09-bell", labelZh: "铃铛", labelEn: "Bell" },
  { id: "10-sailboat", labelZh: "帆船", labelEn: "Sailboat" },
  { id: "11-balloon", labelZh: "气球", labelEn: "Balloon" },
  { id: "12-leaf", labelZh: "绿叶", labelEn: "Leaf" },
] as const;

const PRESET_ID_SET = new Set<string>(BOT_AVATAR_PRESETS.map((p) => p.id));

// Exact FNV-1a 32-bit hashes of the 24 bundled 192x192 transparent RGBA PNG data URLs
// (both light `aether` and dark `astra` variants) so saved avatars stay
// 100% compatible with Host/Relay AvatarCodec while remaining theme-aware on web/desktop/android.
const PRESET_DATA_URL_HASH_TO_ID: Record<string, BotAvatarPresetId> = {
  "05780f32": "01-cloud",
  "7d1cc9b0": "01-cloud",
  "55ff360d": "02-star",
  "00bb7314": "02-star",
  "ec1b3b63": "03-house",
  "e051e181": "03-house",
  "90b98457": "04-moon",
  "acf9ca47": "04-moon",
  "d90ef214": "05-raindrop",
  "4c64ea0e": "05-raindrop",
  "72f0e76c": "06-flower",
  "3aed9c11": "06-flower",
  "35c317ec": "07-heart",
  "ea0ab836": "07-heart",
  "8b634213": "08-umbrella",
  "0c7bf1e0": "08-umbrella",
  "cfeaedae": "09-bell",
  "6b920afc": "09-bell",
  "c3e47553": "10-sailboat",
  "f7d97626": "10-sailboat",
  "6db33c28": "11-balloon",
  "4886dd65": "11-balloon",
  "17bfca3e": "12-leaf",
  "ce4a8670": "12-leaf",
};

function fnv1a32(input: string): number {
  let h = 0x811c9dc5;
  for (let i = 0; i < input.length; i++) {
    h ^= input.charCodeAt(i);
    h = Math.imul(h, 16777619);
  }
  return h >>> 0;
}

export function fnv1aHex(input: string): string {
  return fnv1a32(input).toString(16).padStart(8, "0");
}

function normalizeBaseUrl(): string {
  const base = import.meta.env?.BASE_URL ?? "/";
  return base.endsWith("/") ? base : `${base}/`;
}

export function getBotPresetUrl(id: BotAvatarPresetId, dark: boolean): string {
  const variant = dark ? "astra" : "aether";
  return `${normalizeBaseUrl()}bots/${id}-${variant}.png`;
}

export function defaultBotAvatarPresetId(name: string, isHome?: boolean): BotAvatarPresetId {
  if (isHome) return "01-cloud";
  const idx = fnv1a32(name.trim() || "bot") % BOT_AVATAR_PRESETS.length;
  return BOT_AVATAR_PRESETS[idx]!.id;
}

export function detectBotAvatarPresetId(avatar?: string | null): BotAvatarPresetId | null {
  const clean = avatar?.trim();
  if (!clean) return null;
  if (clean.startsWith("preset:")) {
    const id = clean.slice("preset:".length);
    return PRESET_ID_SET.has(id) ? (id as BotAvatarPresetId) : null;
  }
  const urlMatch = clean.match(/(?:^|\/)bots\/(\d{2}-[a-z]+)-(?:aether|astra)\.png(?:$|\?)/i);
  if (urlMatch && PRESET_ID_SET.has(urlMatch[1]!)) {
    return urlMatch[1] as BotAvatarPresetId;
  }
  if (clean.startsWith("data:image/png;base64,")) {
    const matched = PRESET_DATA_URL_HASH_TO_ID[fnv1aHex(clean)];
    if (matched) return matched;
  }
  return null;
}

const presetDataUrlCache = new Map<string, Promise<string | null>>();

export function loadBotPresetDataUrl(
  id: BotAvatarPresetId,
  dark: boolean,
): Promise<string | null> {
  const key = `${id}:${dark ? "astra" : "aether"}`;
  const existing = presetDataUrlCache.get(key);
  if (existing) return existing;

  const task = (async () => {
    try {
      const res = await fetch(getBotPresetUrl(id, dark));
      if (!res.ok) return null;
      const blob = await res.blob();
      return await new Promise<string | null>((resolve) => {
        const reader = new FileReader();
        reader.onload = () => {
          const result = typeof reader.result === "string" ? reader.result : "";
          resolve(result.startsWith("data:image/") ? result : null);
        };
        reader.onerror = () => resolve(null);
        reader.readAsDataURL(blob);
      });
    } catch {
      return null;
    }
  })();

  presetDataUrlCache.set(key, task);
  void task.then((res) => {
    if (!res) presetDataUrlCache.delete(key);
  });
  return task;
}
