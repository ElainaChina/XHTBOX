import fs from "node:fs";
import path from "node:path";
import { app } from "electron";
import type {
  BrowserDownloadItem,
  BrowserHistoryEntry,
  BrowserPermissionDecision,
  BrowserPreferences,
  BrowserSiteRule,
} from "../shared/bridge.js";

const MAX_HISTORY_ENTRIES = 500;
const MAX_DOWNLOAD_ENTRIES = 120;

export const DEFAULT_BROWSER_PREFERENCES: BrowserPreferences = {
  browserUseEnabled: true,
  externalLinkTarget: "builtin",
  localLinkTarget: "builtin",
  showFullUrl: false,
  commentScreenshotMode: "always",
  downloadDir: "",
  askBeforeDownload: false,
  historyAccessPolicy: "ask",
  defaultBrowsePolicy: "allow",
  defaultDownloadPolicy: "allow",
  siteRules: [],
  cdpEnabled: false,
};

function dataFilePath(filename: string): string | null {
  try {
    return path.join(app.getPath("userData"), filename);
  } catch {
    return null;
  }
}

function readJsonFile<T>(filename: string, fallback: T): T {
  const file = dataFilePath(filename);
  if (!file) return fallback;
  try {
    if (!fs.existsSync(file)) return fallback;
    return JSON.parse(fs.readFileSync(file, "utf8")) as T;
  } catch {
    return fallback;
  }
}

function writeJsonFile(filename: string, payload: unknown): void {
  const file = dataFilePath(filename);
  if (!file) return;
  try {
    fs.mkdirSync(path.dirname(file), { recursive: true });
    fs.writeFileSync(file, JSON.stringify(payload, null, 2), "utf8");
  } catch {
    void 0;
  }
}

function normalizeDecision(raw: unknown, fallback: BrowserPermissionDecision): BrowserPermissionDecision {
  if (raw === "allow" || raw === "ask" || raw === "deny") return raw;
  return fallback;
}

export function normalizeSiteOriginPattern(raw: string): string {
  const trimmed = raw.trim();
  if (!trimmed) return "";
  try {
    const withScheme = /^[a-zA-Z][a-zA-Z0-9+.-]*:\/\//.test(trimmed)
      ? trimmed
      : /^(localhost|127\.0\.0\.1|\[::1\])(:\d+)?/.test(trimmed)
        ? `http://${trimmed}`
        : `https://${trimmed}`;
    const parsed = new URL(withScheme);
    return parsed.origin.toLowerCase();
  } catch {
    return trimmed.toLowerCase().replace(/\/+$/, "");
  }
}

function normalizeSiteRules(raw: unknown): BrowserSiteRule[] {
  if (!Array.isArray(raw)) return [];
  const seen = new Set<string>();
  const out: BrowserSiteRule[] = [];
  for (const item of raw) {
    if (!item || typeof item !== "object") continue;
    const obj = item as Partial<BrowserSiteRule>;
    const origin = normalizeSiteOriginPattern(String(obj.origin ?? ""));
    if (!origin || seen.has(origin)) continue;
    seen.add(origin);
    out.push({
      origin,
      browse: normalizeDecision(obj.browse, "allow"),
      download: normalizeDecision(obj.download, "allow"),
    });
  }
  return out;
}

export class BrowserDataStore {
  private prefs: BrowserPreferences;
  private history: BrowserHistoryEntry[];
  private downloads: BrowserDownloadItem[];

  constructor() {
    const rawPrefs = readJsonFile<Partial<BrowserPreferences>>("browser-settings.json", {});
    this.prefs = {
      browserUseEnabled: rawPrefs.browserUseEnabled !== false,
      externalLinkTarget: rawPrefs.externalLinkTarget === "system" ? "system" : "builtin",
      localLinkTarget: rawPrefs.localLinkTarget === "system" ? "system" : "builtin",
      showFullUrl: Boolean(rawPrefs.showFullUrl),
      commentScreenshotMode: rawPrefs.commentScreenshotMode === "never" ? "never" : "always",
      downloadDir: typeof rawPrefs.downloadDir === "string" ? rawPrefs.downloadDir.trim() : "",
      askBeforeDownload: Boolean(rawPrefs.askBeforeDownload),
      historyAccessPolicy: normalizeDecision(rawPrefs.historyAccessPolicy, "ask"),
      defaultBrowsePolicy: normalizeDecision(rawPrefs.defaultBrowsePolicy, "allow"),
      defaultDownloadPolicy: normalizeDecision(rawPrefs.defaultDownloadPolicy, "allow"),
      siteRules: normalizeSiteRules(rawPrefs.siteRules),
      cdpEnabled: Boolean(rawPrefs.cdpEnabled),
    };

    const rawHistory = readJsonFile<BrowserHistoryEntry[]>("browser-history.json", []);
    this.history = Array.isArray(rawHistory) ? rawHistory.slice(0, MAX_HISTORY_ENTRIES) : [];

    const rawDownloads = readJsonFile<BrowserDownloadItem[]>("browser-downloads.json", []);
    this.downloads = Array.isArray(rawDownloads)
      ? rawDownloads.slice(0, MAX_DOWNLOAD_ENTRIES).map((item) =>
          item.state === "progressing" ? { ...item, state: "interrupted" } : item,
        )
      : [];
  }

  getPreferences(): BrowserPreferences {
    return {
      ...this.prefs,
      siteRules: this.prefs.siteRules.map((r) => ({ ...r })),
    };
  }

  updatePreferences(patch: Partial<BrowserPreferences>): BrowserPreferences {
    this.prefs = {
      browserUseEnabled:
        patch.browserUseEnabled !== undefined
          ? Boolean(patch.browserUseEnabled)
          : this.prefs.browserUseEnabled,
      externalLinkTarget:
        patch.externalLinkTarget === "system" || patch.externalLinkTarget === "builtin"
          ? patch.externalLinkTarget
          : this.prefs.externalLinkTarget,
      localLinkTarget:
        patch.localLinkTarget === "system" || patch.localLinkTarget === "builtin"
          ? patch.localLinkTarget
          : this.prefs.localLinkTarget,
      showFullUrl:
        patch.showFullUrl !== undefined ? Boolean(patch.showFullUrl) : this.prefs.showFullUrl,
      commentScreenshotMode:
        patch.commentScreenshotMode === "never" || patch.commentScreenshotMode === "always"
          ? patch.commentScreenshotMode
          : this.prefs.commentScreenshotMode,
      downloadDir:
        patch.downloadDir !== undefined ? String(patch.downloadDir).trim() : this.prefs.downloadDir,
      askBeforeDownload:
        patch.askBeforeDownload !== undefined
          ? Boolean(patch.askBeforeDownload)
          : this.prefs.askBeforeDownload,
      historyAccessPolicy:
        patch.historyAccessPolicy !== undefined
          ? normalizeDecision(patch.historyAccessPolicy, this.prefs.historyAccessPolicy)
          : this.prefs.historyAccessPolicy,
      defaultBrowsePolicy:
        patch.defaultBrowsePolicy !== undefined
          ? normalizeDecision(patch.defaultBrowsePolicy, this.prefs.defaultBrowsePolicy)
          : this.prefs.defaultBrowsePolicy,
      defaultDownloadPolicy:
        patch.defaultDownloadPolicy !== undefined
          ? normalizeDecision(patch.defaultDownloadPolicy, this.prefs.defaultDownloadPolicy)
          : this.prefs.defaultDownloadPolicy,
      siteRules:
        patch.siteRules !== undefined ? normalizeSiteRules(patch.siteRules) : this.prefs.siteRules,
      cdpEnabled:
        patch.cdpEnabled !== undefined ? Boolean(patch.cdpEnabled) : this.prefs.cdpEnabled,
    };
    writeJsonFile("browser-settings.json", this.prefs);
    return this.getPreferences();
  }

  evaluateSitePolicy(
    rawUrl: string,
    kind: "browse" | "download",
  ): { decision: BrowserPermissionDecision; origin: string } {
    let origin = "";
    let hostname = "";
    try {
      const parsed = new URL(rawUrl);
      origin = parsed.origin.toLowerCase();
      hostname = parsed.hostname.toLowerCase();
    } catch {
      origin = rawUrl.trim().toLowerCase();
    }

    for (const rule of this.prefs.siteRules) {
      if (rule.origin === origin) {
        return { decision: kind === "download" ? rule.download : rule.browse, origin };
      }
      try {
        const ruleHost = new URL(rule.origin).hostname.toLowerCase();
        if (hostname && (hostname === ruleHost || hostname.endsWith(`.${ruleHost}`))) {
          return { decision: kind === "download" ? rule.download : rule.browse, origin: origin || rule.origin };
        }
      } catch {
        if (origin && origin.includes(rule.origin)) {
          return { decision: kind === "download" ? rule.download : rule.browse, origin };
        }
      }
    }

    return {
      decision: kind === "download" ? this.prefs.defaultDownloadPolicy : this.prefs.defaultBrowsePolicy,
      origin,
    };
  }

  recordHistory(url: string, title: string): void {
    const cleanUrl = url.trim();
    if (!cleanUrl || (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://"))) {
      return;
    }
    const now = Date.now();
    const cleanTitle = title.trim() || cleanUrl;
    const latest = this.history[0];
    if (latest && latest.url === cleanUrl && now - latest.visitedAt < 30_000) {
      latest.title = cleanTitle;
      latest.visitedAt = now;
      writeJsonFile("browser-history.json", this.history);
      return;
    }
    const entry: BrowserHistoryEntry = {
      id: `h-${now}-${Math.random().toString(36).slice(2, 7)}`,
      url: cleanUrl,
      title: cleanTitle,
      visitedAt: now,
    };
    this.history = [entry, ...this.history].slice(0, MAX_HISTORY_ENTRIES);
    writeJsonFile("browser-history.json", this.history);
  }

  getHistory(query?: string): BrowserHistoryEntry[] {
    const q = (query ?? "").trim().toLowerCase();
    if (!q) return this.history.slice(0, 200);
    return this.history
      .filter((h) => h.title.toLowerCase().includes(q) || h.url.toLowerCase().includes(q))
      .slice(0, 200);
  }

  deleteHistoryItem(id: string): BrowserHistoryEntry[] {
    this.history = this.history.filter((h) => h.id !== id);
    writeJsonFile("browser-history.json", this.history);
    return this.getHistory();
  }

  clearHistory(): void {
    this.history = [];
    writeJsonFile("browser-history.json", this.history);
  }

  upsertDownload(item: BrowserDownloadItem): BrowserDownloadItem[] {
    const idx = this.downloads.findIndex((d) => d.id === item.id);
    if (idx >= 0) {
      this.downloads[idx] = { ...item };
    } else {
      this.downloads = [{ ...item }, ...this.downloads].slice(0, MAX_DOWNLOAD_ENTRIES);
    }
    if (item.state !== "progressing") {
      writeJsonFile("browser-downloads.json", this.downloads);
    }
    return this.getDownloads();
  }

  getDownloads(): BrowserDownloadItem[] {
    return this.downloads.map((d) => ({ ...d }));
  }

  clearDownloads(): void {
    this.downloads = this.downloads.filter((d) => d.state === "progressing");
    writeJsonFile("browser-downloads.json", this.downloads);
  }
}
