import { useMemo } from "react";
import { useI18n } from "../../i18n";
import { useSettingsStore } from "../../stores/settingsStore";
import { useSuperStore } from "../../stores/superStore";
import { resolveThemeEffortPalette } from "../chat/ThinkingEffortSlider";

const EFFORT_STARS = [
  { left: "14%", top: "26%", size: 2, delay: "0s" },
  { left: "34%", top: "72%", size: 1.8, delay: "0.55s" },
  { left: "66%", top: "24%", size: 2.2, delay: "0.95s" },
  { left: "86%", top: "68%", size: 1.8, delay: "0.3s" },
];

function NodeGlyph({ active }: { active: boolean }) {
  return (
    <svg
      width="12"
      height="12"
      viewBox="0 0 16 16"
      fill="none"
      aria-hidden="true"
      className="shrink-0"
    >
      <circle
        cx="8"
        cy="8"
        r="5.2"
        stroke="currentColor"
        strokeWidth="1.25"
        opacity={active ? 0.36 : 0.28}
      />
      <circle cx="8" cy="8" r="2.2" fill="currentColor" />
    </svg>
  );
}

function OrbitGlyph() {
  return (
    <svg
      width="13"
      height="13"
      viewBox="0 0 16 16"
      fill="none"
      aria-hidden="true"
      className="shrink-0"
    >
      <ellipse
        cx="8"
        cy="8"
        rx="6.4"
        ry="2.8"
        transform="rotate(-26 8 8)"
        stroke="currentColor"
        strokeWidth="1.25"
      />
      <circle cx="8" cy="8" r="1.55" fill="currentColor" />
      <circle cx="12.9" cy="5.5" r="1.05" fill="currentColor" />
    </svg>
  );
}

export function ModeSwitcher({
  activeView,
  onChange,
  compact = false,
  className = "",
}: {
  activeView: "chat" | "super";
  onChange: (view: "chat" | "super") => void;
  compact?: boolean;
  className?: string;
}) {
  const { t } = useI18n();
  const dark = useSettingsStore((s) => s.dark);
  const themePreset = useSettingsStore((s) => s.themePreset);
  const customAccent = useSettingsStore((s) => s.customAccent);
  const activeWorkersCount = useSuperStore((s) => {
    const workers = s.state?.workers;
    if (!workers || workers.length === 0) return 0;
    let count = 0;
    for (const w of workers) {
      if (
        w.status === "running" ||
        w.status === "working" ||
        w.status === "waiting_input" ||
        w.status === "waiting_approval" ||
        w.status === "waiting"
      ) {
        count++;
      }
    }
    return count;
  });

  const isOrbit = activeView === "super";
  const effortVisual = useMemo(
    () => resolveThemeEffortPalette(themePreset, customAccent, dark).xhigh,
    [customAccent, dark, themePreset],
  );

  return (
    <div
      data-ui-id="ModeSwitcher"
      role="tablist"
      aria-label="Workspace mode"
      className={`pi-no-drag relative grid shrink-0 grid-cols-2 items-center rounded-full p-[2px] select-none ${
        compact ? "min-h-[26px] w-[178px]" : "min-h-[30px] w-full max-w-[198px]"
      } ${className}`}
      style={{
        background: "var(--pi-wash)",
        border: "1px solid var(--pi-canvas-border)",
      }}
    >
      <span
        aria-hidden="true"
        className={`pointer-events-none absolute top-[2px] bottom-[2px] left-[2px] w-[calc(50%-2px)] overflow-hidden rounded-full motion-reduce:transition-none ${
          isOrbit ? effortVisual.effectClass : ""
        }`}
        style={{
          background: isOrbit ? undefined : "var(--pi-canvas)",
          backgroundImage: isOrbit ? effortVisual.trackBg : undefined,
          transform: isOrbit ? "translateX(100%)" : "translateX(0%)",
          boxShadow: isOrbit ? effortVisual.glow : "0 1px 2px rgba(15, 23, 42, 0.06)",
          transition:
            "transform 240ms cubic-bezier(0.22, 1, 0.36, 1), box-shadow 220ms ease, background-color 180ms ease",
        }}
      >
        {isOrbit &&
          effortVisual.stars &&
          EFFORT_STARS.map((star, idx) => (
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
      </span>

      <button
        type="button"
        role="tab"
        aria-selected={!isOrbit}
        onClick={() => onChange("chat")}
        className="relative z-10 flex min-h-[22px] items-center justify-center gap-1.5 rounded-full text-[11.5px] font-semibold whitespace-nowrap transition-colors duration-150 motion-safe:active:scale-[0.97]"
        style={{
          color: !isOrbit ? "var(--pi-ink)" : "var(--pi-ink-tertiary)",
        }}
      >
        <NodeGlyph active={!isOrbit} />
        <span>{t("management.scopePi")}</span>
      </button>

      <button
        type="button"
        role="tab"
        aria-selected={isOrbit}
        onClick={() => onChange("super")}
        className="relative z-10 flex min-h-[22px] items-center justify-center gap-1 rounded-full text-[11.5px] font-semibold whitespace-nowrap transition-colors duration-150 motion-safe:active:scale-[0.97]"
        style={{
          color: isOrbit ? "#F8FAFF" : "var(--pi-ink-tertiary)",
        }}
      >
        <OrbitGlyph />
        <span>{t("management.scopeSuper")}</span>
        {activeWorkersCount > 0 && (
          <span
            className="inline-flex min-h-[14px] min-w-[14px] items-center justify-center rounded-full px-1 text-[9.5px] font-bold tabular-nums"
            style={{
              background: isOrbit ? "rgba(255, 255, 255, 0.24)" : "var(--pi-accent-soft)",
              color: isOrbit ? "#FFFFFF" : "var(--pi-accent)",
            }}
          >
            {activeWorkersCount}
          </span>
        )}
      </button>
    </div>
  );
}
