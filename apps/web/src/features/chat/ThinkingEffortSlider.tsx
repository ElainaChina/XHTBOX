import { useCallback, useMemo, useRef, useState } from "react";
import type { ThinkingLevel } from "../../api/types";
import { type I18nKey, useI18n } from "../../i18n";
import type { ThemePresetId } from "../../platform/theme";
import { useSettingsStore } from "../../stores/settingsStore";

const THINKING_KEY_MAP: Record<ThinkingLevel, I18nKey> = {
  off: "model.thinkingOff",
  minimal: "model.thinkingMinimal",
  low: "model.thinkingLow",
  medium: "model.thinkingMedium",
  high: "model.thinkingHigh",
  xhigh: "model.thinkingXhigh",
  max: "model.thinkingMax",
};

interface LevelVisual {
  labelColor: string;
  trackBg: string;
  glow: string;
  effectClass: string;
  stars: boolean;
}

export function resolveThemeEffortPalette(
  preset: ThemePresetId,
  customAccent: string | null,
  dark: boolean,
): Record<ThinkingLevel, LevelVisual> {
  if (customAccent) {
    const a = "var(--pi-accent)";
    return {
      off: {
        labelColor: "var(--pi-ink-tertiary)",
        trackBg: "linear-gradient(90deg, var(--pi-hairline) 0%, var(--pi-wash) 100%)",
        glow: "none",
        effectClass: "pi-effort-off",
        stars: false,
      },
      minimal: {
        labelColor: "var(--pi-ink-secondary)",
        trackBg: `linear-gradient(90deg, color-mix(in srgb, ${a} 36%, var(--pi-ink-tertiary)) 0%, color-mix(in srgb, ${a} 54%, var(--pi-wash)) 100%)`,
        glow: `0 0 10px color-mix(in srgb, ${a} 20%, transparent)`,
        effectClass: "pi-effort-minimal",
        stars: false,
      },
      low: {
        labelColor: a,
        trackBg: `linear-gradient(90deg, color-mix(in srgb, ${a} 66%, var(--pi-ink-secondary)) 0%, color-mix(in srgb, ${a} 88%, #ffffff) 100%)`,
        glow: `0 0 12px color-mix(in srgb, ${a} 26%, transparent)`,
        effectClass: "pi-effort-low",
        stars: false,
      },
      medium: {
        labelColor: a,
        trackBg: `linear-gradient(90deg, color-mix(in srgb, ${a} 85%, #000000) 0%, ${a} 100%)`,
        glow: `0 0 14px color-mix(in srgb, ${a} 34%, transparent)`,
        effectClass: "pi-effort-medium",
        stars: false,
      },
      high: {
        labelColor: a,
        trackBg: `linear-gradient(90deg, color-mix(in srgb, ${a} 78%, #111113) 0%, ${a} 60%, color-mix(in srgb, ${a} 78%, #ffffff) 100%)`,
        glow: `0 0 16px color-mix(in srgb, ${a} 40%, transparent)`,
        effectClass: "pi-effort-high",
        stars: false,
      },
      xhigh: {
        labelColor: a,
        trackBg: `linear-gradient(90deg, color-mix(in srgb, ${a} 68%, #111113) 0%, ${a} 52%, color-mix(in srgb, ${a} 68%, #ffffff) 100%)`,
        glow: `0 0 18px color-mix(in srgb, ${a} 46%, transparent)`,
        effectClass: "pi-effort-ultra",
        stars: true,
      },
      max: {
        labelColor: a,
        trackBg: `linear-gradient(90deg, color-mix(in srgb, ${a} 60%, #09090b) 0%, ${a} 48%, color-mix(in srgb, ${a} 62%, #ffffff) 100%)`,
        glow: `0 0 20px color-mix(in srgb, ${a} 50%, transparent)`,
        effectClass: "pi-effort-ultra",
        stars: true,
      },
    };
  }

  if (preset === "minimal") {
    return {
      off: {
        labelColor: "var(--pi-ink-tertiary)",
        trackBg: "linear-gradient(90deg, var(--pi-hairline) 0%, var(--pi-wash) 100%)",
        glow: "none",
        effectClass: "pi-effort-off",
        stars: false,
      },
      minimal: {
        labelColor: dark ? "#b8b8c2" : "#52525b",
        trackBg: dark
          ? "linear-gradient(90deg, #3f3f46 0%, #71717a 100%)"
          : "linear-gradient(90deg, #71717a 0%, #52525b 100%)",
        glow: "0 0 8px rgba(113, 113, 122, 0.18)",
        effectClass: "pi-effort-minimal",
        stars: false,
      },
      low: {
        labelColor: dark ? "#d4d4dc" : "#3f3f46",
        trackBg: dark
          ? "linear-gradient(90deg, #52525b 0%, #9e9ea8 100%)"
          : "linear-gradient(90deg, #52525b 0%, #3f3f46 100%)",
        glow: "0 0 10px rgba(113, 113, 122, 0.22)",
        effectClass: "pi-effort-low",
        stars: false,
      },
      medium: {
        labelColor: dark ? "#e4e4ea" : "#27272a",
        trackBg: dark
          ? "linear-gradient(90deg, #3f3f46 0%, #71717a 56%, #b8b8c2 100%)"
          : "linear-gradient(90deg, #52525b 0%, #3f3f46 56%, #27272a 100%)",
        glow: "0 0 12px rgba(113, 113, 122, 0.28)",
        effectClass: "pi-effort-medium",
        stars: false,
      },
      high: {
        labelColor: dark ? "#f4f4f6" : "#18181b",
        trackBg: dark
          ? "linear-gradient(90deg, #27272a 0%, #71717a 52%, #d4d4dc 100%)"
          : "linear-gradient(90deg, #3f3f46 0%, #27272a 52%, #18181b 100%)",
        glow: "0 0 14px rgba(161, 161, 170, 0.30)",
        effectClass: "pi-effort-high",
        stars: false,
      },
      xhigh: {
        labelColor: dark ? "#ffffff" : "#111114",
        trackBg: "linear-gradient(90deg, #18181b 0%, #27272a 48%, #3f3f46 84%, #52525b 100%)",
        glow: "0 0 14px rgba(161, 161, 170, 0.34)",
        effectClass: "pi-effort-high",
        stars: false,
      },
      max: {
        labelColor: dark ? "#ffffff" : "#09090b",
        trackBg: "linear-gradient(90deg, #09090b 0%, #27272a 44%, #52525b 82%, #71717a 100%)",
        glow: "0 0 16px rgba(212, 212, 216, 0.38)",
        effectClass: "pi-effort-ultra",
        stars: true,
      },
    };
  }

  if (preset === "oceanic") {
    return {
      off: {
        labelColor: "var(--pi-ink-tertiary)",
        trackBg: "linear-gradient(90deg, #7c96a4 0%, #a8beca 100%)",
        glow: "none",
        effectClass: "pi-effort-off",
        stars: false,
      },
      minimal: {
        labelColor: dark ? "#86c8d4" : "#245764",
        trackBg: "linear-gradient(90deg, #165e73 0%, #2a8a98 100%)",
        glow: "0 0 10px rgba(22, 94, 115, 0.24)",
        effectClass: "pi-effort-minimal",
        stars: false,
      },
      low: {
        labelColor: dark ? "#5eead4" : "#0a727b",
        trackBg: "linear-gradient(90deg, #0e7490 0%, #14b8a6 100%)",
        glow: "0 0 12px rgba(20, 184, 166, 0.28)",
        effectClass: "pi-effort-low",
        stars: false,
      },
      medium: {
        labelColor: dark ? "#63c5ff" : "#075985",
        trackBg: "linear-gradient(90deg, #075985 0%, #0284c7 56%, #0d9488 100%)",
        glow: "0 0 14px rgba(2, 132, 199, 0.34)",
        effectClass: "pi-effort-medium",
        stars: false,
      },
      high: {
        labelColor: dark ? "#3cd6c9" : "#0a6069",
        trackBg: "linear-gradient(90deg, #062f42 0%, #0369a1 50%, #0f766e 100%)",
        glow: "0 0 16px rgba(13, 148, 136, 0.38)",
        effectClass: "pi-effort-high",
        stars: false,
      },
      xhigh: {
        labelColor: dark ? "#5eead4" : "#084c59",
        trackBg: "linear-gradient(90deg, #062331 0%, #0a4d68 44%, #0d7377 78%, #14b8a6 100%)",
        glow: "0 0 18px rgba(45, 212, 191, 0.44)",
        effectClass: "pi-effort-ultra",
        stars: true,
      },
      max: {
        labelColor: dark ? "#99f6e4" : "#073e4a",
        trackBg: "linear-gradient(90deg, #041923 0%, #035388 40%, #0d7377 74%, #2dd4bf 100%)",
        glow: "0 0 20px rgba(45, 212, 191, 0.5)",
        effectClass: "pi-effort-ultra",
        stars: true,
      },
    };
  }

  if (preset === "tokyo-night") {
    return {
      off: {
        labelColor: "var(--pi-ink-tertiary)",
        trackBg: "linear-gradient(90deg, #8b9bb0 0%, #b8c4d4 100%)",
        glow: "none",
        effectClass: "pi-effort-off",
        stars: false,
      },
      minimal: {
        labelColor: dark ? "#a9b3d9" : "#464e70",
        trackBg: "linear-gradient(90deg, #475569 0%, #64748b 100%)",
        glow: "0 0 10px rgba(71, 85, 105, 0.24)",
        effectClass: "pi-effort-minimal",
        stars: false,
      },
      low: {
        labelColor: dark ? "#8aa8ff" : "#3956cc",
        trackBg: "linear-gradient(90deg, #2563eb 0%, #6366f1 100%)",
        glow: "0 0 12px rgba(99, 102, 241, 0.28)",
        effectClass: "pi-effort-low",
        stars: false,
      },
      medium: {
        labelColor: dark ? "#bb9af7" : "#4f46ce",
        trackBg: "linear-gradient(90deg, #3730a3 0%, #6366f1 56%, #8b5cf6 100%)",
        glow: "0 0 14px rgba(139, 92, 246, 0.36)",
        effectClass: "pi-effort-medium",
        stars: false,
      },
      high: {
        labelColor: dark ? "#cba6f7" : "#6d28d9",
        trackBg: "linear-gradient(90deg, #2e1065 0%, #6d28d9 50%, #a855f7 100%)",
        glow: "0 0 16px rgba(168, 85, 247, 0.4)",
        effectClass: "pi-effort-high",
        stars: false,
      },
      xhigh: {
        labelColor: dark ? "#d8b4fe" : "#5b21b6",
        trackBg: "linear-gradient(90deg, #1a1b3a 0%, #4c2a85 44%, #6d28d9 76%, #9d2b6b 100%)",
        glow: "0 0 18px rgba(187, 154, 247, 0.48)",
        effectClass: "pi-effort-ultra",
        stars: true,
      },
      max: {
        labelColor: dark ? "#f5d0fe" : "#4c1d95",
        trackBg: "linear-gradient(90deg, #141530 0%, #5b21b6 38%, #a21caf 74%, #f7768e 100%)",
        glow: "0 0 20px rgba(247, 118, 142, 0.5)",
        effectClass: "pi-effort-ultra",
        stars: true,
      },
    };
  }

  // Default "pi" (Sora — 日光云海 / 星空): sky cerulean -> twilight iris -> starlight aurora
  return {
    off: {
      labelColor: "var(--pi-ink-tertiary)",
      trackBg: "linear-gradient(90deg, #94a3b8 0%, #cbd5e1 100%)",
      glow: "none",
      effectClass: "pi-effort-off",
      stars: false,
    },
    minimal: {
      labelColor: dark ? "#a8c0dd" : "#496385",
      trackBg: "linear-gradient(90deg, #5a7696 0%, #8aa8c9 100%)",
      glow: "0 0 10px rgba(90, 118, 150, 0.22)",
      effectClass: "pi-effort-minimal",
      stars: false,
    },
    low: {
      labelColor: dark ? "#93c5fd" : "#2b62b8",
      trackBg: "linear-gradient(90deg, #2d66be 0%, #60a5fa 100%)",
      glow: "0 0 12px rgba(59, 130, 246, 0.26)",
      effectClass: "pi-effort-low",
      stars: false,
    },
    medium: {
      labelColor: dark ? "#a5b4fc" : "#3a53b8",
      trackBg: "linear-gradient(90deg, #2450a6 0%, #4b78e8 56%, #818cf8 100%)",
      glow: "0 0 14px rgba(99, 102, 241, 0.34)",
      effectClass: "pi-effort-medium",
      stars: false,
    },
    high: {
      labelColor: dark ? "#c4b5fd" : "#4f46b8",
      trackBg: "linear-gradient(90deg, #1d3678 0%, #4347c9 50%, #7c5ef2 100%)",
      glow: "0 0 16px rgba(124, 94, 242, 0.38)",
      effectClass: "pi-effort-high",
      stars: false,
    },
    xhigh: {
      labelColor: dark ? "#bae6fd" : "#3741a8",
      trackBg: "linear-gradient(90deg, #0f1b3d 0%, #3730a3 44%, #6366f1 78%, #93c5fd 100%)",
      glow: "0 0 18px rgba(129, 140, 248, 0.44)",
      effectClass: "pi-effort-ultra",
      stars: true,
    },
    max: {
      labelColor: dark ? "#e0f2fe" : "#2e3594",
      trackBg: "linear-gradient(90deg, #080f26 0%, #312e81 36%, #6d28d9 68%, #60a5fa 90%, #bae6fd 100%)",
      glow: "0 0 20px rgba(96, 165, 250, 0.5)",
      effectClass: "pi-effort-ultra",
      stars: true,
    },
  };
}

const STAR_DOTS = [
  { left: "10%", top: "30%", size: 2.5, delay: "0s" },
  { left: "19%", top: "68%", size: 2, delay: "0.4s" },
  { left: "30%", top: "40%", size: 2.5, delay: "0.9s" },
  { left: "42%", top: "62%", size: 2, delay: "0.2s" },
  { left: "53%", top: "28%", size: 3, delay: "1.1s" },
  { left: "63%", top: "70%", size: 2, delay: "0.6s" },
  { left: "73%", top: "38%", size: 2.5, delay: "1.3s" },
  { left: "82%", top: "64%", size: 2, delay: "0.3s" },
];

export function ThinkingEffortSlider({
  levels,
  value,
  dark,
  onChange,
}: {
  levels: ThinkingLevel[];
  value: ThinkingLevel;
  dark: boolean;
  onChange: (next: ThinkingLevel) => void;
}) {
  const { t } = useI18n();
  const themePreset = useSettingsStore((s) => s.themePreset);
  const customAccent = useSettingsStore((s) => s.customAccent);
  const trackRef = useRef<HTMLDivElement | null>(null);
  const [dragging, setDragging] = useState(false);
  const [previewIdx, setPreviewIdx] = useState<number | null>(null);
  const previewIdxRef = useRef<number | null>(null);

  const palette = useMemo(
    () => resolveThemeEffortPalette(themePreset, customAccent, dark),
    [customAccent, dark, themePreset],
  );

  const count = levels.length;
  const committedIdx = Math.max(0, levels.indexOf(value));
  const activeIdx = dragging && previewIdx !== null ? previewIdx : committedIdx;
  const activeLevel = levels[activeIdx] ?? "off";
  const visual = palette[activeLevel];
  const ratio = count > 1 ? activeIdx / (count - 1) : 1;

  const indexFromClientX = useCallback(
    (clientX: number): number | null => {
      const el = trackRef.current;
      if (!el || count <= 1) return null;
      const rect = el.getBoundingClientRect();
      if (rect.width <= 0) return null;
      const pad = 13;
      const usable = Math.max(1, rect.width - pad * 2);
      const frac = Math.min(1, Math.max(0, (clientX - rect.left - pad) / usable));
      return Math.round(frac * (count - 1));
    },
    [count],
  );

  if (count <= 1) return null;

  const labelText = t(THINKING_KEY_MAP[activeLevel]);

  return (
    <div data-ui-id="ThinkingEffortSlider" className="space-y-2 px-1 py-1 select-none">
      <div className="flex items-center justify-between gap-2">
        <span className="text-[11.5px] font-medium" style={{ color: "var(--pi-ink-tertiary)" }}>
          {t("model.thinkingLevel")}
        </span>
        <span
          className="text-[12px] font-semibold transition-colors duration-200"
          style={{ color: visual.labelColor }}
        >
          {labelText}
        </span>
      </div>

      <div
        ref={trackRef}
        role="slider"
        tabIndex={0}
        aria-label={t("model.thinkingLevel")}
        aria-valuemin={0}
        aria-valuemax={count - 1}
        aria-valuenow={activeIdx}
        aria-valuetext={labelText}
        onPointerDown={(e) => {
          e.preventDefault();
          e.currentTarget.setPointerCapture(e.pointerId);
          setDragging(true);
          const idx = indexFromClientX(e.clientX);
          if (idx !== null) {
            previewIdxRef.current = idx;
            setPreviewIdx(idx);
          }
        }}
        onPointerMove={(e) => {
          if (!dragging) return;
          const idx = indexFromClientX(e.clientX);
          if (idx !== null && idx !== previewIdxRef.current) {
            previewIdxRef.current = idx;
            setPreviewIdx(idx);
          }
        }}
        onPointerUp={(e) => {
          if (e.currentTarget.hasPointerCapture(e.pointerId)) {
            e.currentTarget.releasePointerCapture(e.pointerId);
          }
          const finalIdx = indexFromClientX(e.clientX) ?? previewIdxRef.current;
          setDragging(false);
          setPreviewIdx(null);
          previewIdxRef.current = null;
          if (finalIdx !== null) {
            const next = levels[finalIdx];
            if (next && next !== value) {
              onChange(next);
            }
          }
        }}
        onPointerCancel={() => {
          setDragging(false);
          setPreviewIdx(null);
          previewIdxRef.current = null;
        }}
        onKeyDown={(e) => {
          if (e.key === "ArrowRight" || e.key === "ArrowUp") {
            e.preventDefault();
            const next = levels[Math.min(count - 1, activeIdx + 1)];
            if (next) onChange(next);
          } else if (e.key === "ArrowLeft" || e.key === "ArrowDown") {
            e.preventDefault();
            const next = levels[Math.max(0, activeIdx - 1)];
            if (next) onChange(next);
          } else if (e.key === "Home") {
            e.preventDefault();
            onChange(levels[0]);
          } else if (e.key === "End") {
            e.preventDefault();
            onChange(levels[count - 1]);
          }
        }}
        className="relative h-[26px] w-full cursor-pointer rounded-full outline-none focus-visible:ring-2 focus-visible:ring-[var(--pi-accent)]"
        style={{
          background: "var(--pi-wash)",
          border: "0.5px solid var(--pi-hairline)",
        }}
      >
        <div className="pointer-events-none absolute inset-0 flex items-center justify-between px-[11px]">
          {levels.map((lvl, idx) => (
            <span
              key={lvl}
              className="h-1 w-1 rounded-full transition-opacity duration-200"
              style={{
                background: "var(--pi-ink-tertiary)",
                opacity: idx > activeIdx ? 0.35 : 0,
              }}
            />
          ))}
        </div>

        <div
          className={`pi-effort-fill ${visual.effectClass} pointer-events-none absolute top-0 bottom-0 left-0 overflow-hidden rounded-full ${
            dragging ? "" : "transition-[width] duration-200 ease-out"
          }`}
          style={{
            width: `calc(26px + (100% - 26px) * ${ratio})`,
            backgroundImage: visual.trackBg,
            boxShadow: visual.glow,
          }}
        >
          {visual.stars &&
            STAR_DOTS.map((star, idx) => (
              <span
                key={idx}
                className="pi-effort-star"
                style={{
                  left: star.left,
                  top: star.top,
                  width: star.size,
                  height: star.size,
                  animationDelay: star.delay,
                }}
              />
            ))}
        </div>

        <div
          className={`pointer-events-none absolute top-[3px] h-[20px] w-[20px] rounded-full bg-white ${
            dragging ? "scale-105" : "transition-[left,transform] duration-200 ease-out"
          }`}
          style={{
            left: `calc(3px + (100% - 26px) * ${ratio})`,
            boxShadow: "0 1px 4px rgba(0,0,0,0.22), 0 0 0 0.5px rgba(0,0,0,0.08)",
          }}
        />
      </div>
    </div>
  );
}
