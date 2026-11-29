import { useSettingsStore } from "../../stores/settingsStore";

/**
 * Curated per-theme structural atmosphere backdrop rendered behind workspace content.
 * Each theme has a distinct visual grammar rather than generic corner color blobs:
 * - Sora ("pi"): Light = sculpted pure-white cumulus clouds on crisp crystal sky (zero yellow);
 *                Dark = deep celestial aurora with 4-point twinkling constellations.
 * - Oceanic:     Light = sunlit coastal mineral sea with diagonal caustic rays & layered wave contours;
 *                Dark = abyssal trench with descending underwater light shafts, deep wave ribbons & bioluminescent motes.
 * - Tokyo Night: Light = crisp indigo-mist urban morning with diagonal daylight shafts & minimalist Tokyo skyline silhouette;
 *                Dark = midnight skyline & Tokyo Tower spire backlit by soft neon horizon glow + gossamer rain streaks.
 * - Minimal:     Returns null (pure distraction-free architectural canvas).
 */
export function ThemeAtmosphereBackdrop() {
  const themePreset = useSettingsStore((s) => s.themePreset);
  const dark = useSettingsStore((s) => s.dark);

  if (themePreset === "minimal") return null;

  if (themePreset === "pi") {
    return dark ? <SoraStarfieldLayer /> : <SoraCloudscapeLayer />;
  }

  if (themePreset === "oceanic") {
    return dark ? <OceanicAbyssLayer /> : <OceanicReefLayer />;
  }

  if (themePreset === "tokyo-night") {
    return dark ? <TokyoMidnightLayer /> : <TokyoDaylightLayer />;
  }

  return null;
}

function SoraCloudscapeLayer() {
  return (
    <div aria-hidden="true" className="pi-theme-backdrop pointer-events-none absolute inset-0 z-0 overflow-hidden select-none">
      {/* Crisp crystal high-altitude sky band (top 36% only — zero yellow, pure white reading floor below) */}
      <div
        className="absolute inset-0"
        style={{
          background:
            "linear-gradient(180deg, rgba(164, 210, 252, 0.46) 0%, rgba(208, 232, 255, 0.24) 18%, rgba(242, 248, 255, 0.06) 36%, rgba(255, 255, 255, 0) 54%)",
        }}
      />
      {/* Sculpted layered pure-white cumulus cloud banks drifting slowly */}
      <svg
        viewBox="0 0 1440 520"
        preserveAspectRatio="xMidYMin slice"
        className="pi-cloud-drift-slow absolute inset-x-0 top-0 h-[56%] w-[108%] -left-[4%]"
      >
        <defs>
          <filter id="sora-cloud-soft" x="-10%" y="-20%" width="120%" height="140%">
            <feGaussianBlur stdDeviation="7" />
          </filter>
          <filter id="sora-cloud-far" x="-10%" y="-20%" width="120%" height="140%">
            <feGaussianBlur stdDeviation="14" />
          </filter>
          <linearGradient id="sora-cloud-shadow" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stopColor="#BFD9F5" stopOpacity="0.56" />
            <stop offset="100%" stopColor="#E6F0FB" stopOpacity="0" />
          </linearGradient>
          <linearGradient id="sora-cloud-white" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stopColor="#FFFFFF" stopOpacity="0.98" />
            <stop offset="72%" stopColor="#FFFFFF" stopOpacity="0.88" />
            <stop offset="100%" stopColor="#FFFFFF" stopOpacity="0" />
          </linearGradient>
        </defs>

        {/* Distant cool silver-sky cloud contour for 3D relief */}
        <g filter="url(#sora-cloud-far)">
          <path
            d="M-60 220 C40 158 130 138 230 162 C295 102 405 92 490 138 C575 104 690 112 760 162 C850 108 975 104 1060 152 C1155 106 1280 118 1360 166 C1420 144 1480 160 1520 186 L1520 320 L-60 320 Z"
            fill="url(#sora-cloud-shadow)"
          />
        </g>

        {/* Foreground luminous pure-white cumulus banks */}
        <g filter="url(#sora-cloud-soft)">
          {/* Left cumulus cluster */}
          <path
            d="M-40 232 C15 162 95 132 175 154 C222 88 325 76 398 124 C446 100 512 116 548 160 C585 156 622 180 640 224 L-40 285 Z"
            fill="url(#sora-cloud-white)"
          />
          {/* Right high-altitude cumulus cluster */}
          <path
            d="M780 218 C835 152 925 128 1005 146 C1065 82 1178 76 1252 128 C1315 100 1405 122 1480 180 L1480 278 L780 278 Z"
            fill="url(#sora-cloud-white)"
          />
          {/* Center drifting cumulus tuft */}
          <path
            d="M520 198 C560 150 622 134 676 146 C714 104 786 102 828 142 C868 134 912 154 934 196 Z"
            fill="url(#sora-cloud-white)"
          />
        </g>
      </svg>

      {/* Secondary high wispy veil + gentle lower horizon cloud bed */}
      <svg
        viewBox="0 0 1440 260"
        preserveAspectRatio="xMidYMin slice"
        className="pi-cloud-drift-fast absolute inset-x-0 top-0 h-[30%] w-[112%] -left-[6%] opacity-85"
      >
        <defs>
          <filter id="sora-cloud-wisp" x="-10%" y="-30%" width="120%" height="160%">
            <feGaussianBlur stdDeviation="12" />
          </filter>
        </defs>
        <g filter="url(#sora-cloud-wisp)">
          <ellipse cx="320" cy="82" rx="190" ry="30" fill="#FFFFFF" fillOpacity="0.86" />
          <ellipse cx="1120" cy="70" rx="220" ry="32" fill="#FFFFFF" fillOpacity="0.82" />
        </g>
      </svg>

      {/* Subtle soft bottom cloud horizon cradling the composer */}
      <svg
        viewBox="0 0 1440 220"
        preserveAspectRatio="xMidYMax slice"
        className="pi-cloud-drift-slow absolute inset-x-0 bottom-0 h-[24%] w-[108%] -left-[4%]"
      >
        <defs>
          <filter id="sora-cloud-floor" x="-10%" y="-20%" width="120%" height="140%">
            <feGaussianBlur stdDeviation="14" />
          </filter>
          <linearGradient id="sora-cloud-bottom-mist" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stopColor="#D6E8FA" stopOpacity="0.34" />
            <stop offset="100%" stopColor="#EBF4FD" stopOpacity="0.52" />
          </linearGradient>
        </defs>
        <g filter="url(#sora-cloud-floor)">
          <path
            d="M-60 158 C80 112 220 96 360 128 C470 76 620 74 730 122 C860 84 1020 90 1140 132 C1250 100 1380 112 1500 150 L1500 240 L-60 240 Z"
            fill="url(#sora-cloud-bottom-mist)"
          />
          <path
            d="M-40 184 C110 138 250 132 390 156 C520 118 680 118 810 156 C960 124 1140 128 1280 162 C1370 144 1440 152 1500 176 L1500 240 L-40 240 Z"
            fill="#FFFFFF"
            fillOpacity="0.88"
          />
        </g>
      </svg>
    </div>
  );
}

function SoraStarfieldLayer() {
  const stars = [
    { x: 112, y: 74, r: 1.4, glint: false },
    { x: 248, y: 46, r: 1.8, glint: true },
    { x: 392, y: 112, r: 1.2, glint: false },
    { x: 540, y: 58, r: 1.3, glint: false },
    { x: 710, y: 42, r: 1.9, glint: true },
    { x: 892, y: 94, r: 1.3, glint: false },
    { x: 1068, y: 52, r: 1.7, glint: true },
    { x: 1244, y: 88, r: 1.2, glint: false },
    { x: 1362, y: 48, r: 1.4, glint: false },
    { x: 184, y: 186, r: 1.1, glint: false },
    { x: 478, y: 172, r: 1.2, glint: false },
    { x: 964, y: 182, r: 1.5, glint: true },
    { x: 1296, y: 194, r: 1.1, glint: false },
    { x: 320, y: 274, r: 1.0, glint: false },
    { x: 1140, y: 266, r: 1.2, glint: false },
  ];
  return (
    <div aria-hidden="true" className="pi-theme-backdrop pointer-events-none absolute inset-0 z-0 overflow-hidden select-none">
      <div
        className="absolute inset-0"
        style={{
          backgroundImage:
            "radial-gradient(58% 42% at 80% 6%, rgba(56, 189, 248, 0.14) 0%, rgba(99, 102, 241, 0.08) 46%, transparent 76%), radial-gradient(50% 38% at 18% 16%, rgba(129, 140, 248, 0.13) 0%, rgba(167, 139, 250, 0.05) 48%, transparent 78%), linear-gradient(180deg, rgba(14, 27, 58, 0.72) 0%, rgba(11, 19, 43, 0.30) 38%, rgba(7, 11, 24, 0) 74%)",
        }}
      />
      <svg
        viewBox="0 0 1440 420"
        preserveAspectRatio="xMidYMin slice"
        className="pi-starfield-breathe absolute inset-x-0 top-0 h-[55%] w-full"
      >
        {stars.map((s, idx) => (
          <g key={idx} opacity={s.glint ? 0.9 : 0.65}>
            <circle cx={s.x} cy={s.y} r={s.r} fill={s.glint ? "#E0F2FE" : "#DCE8FF"} />
            {s.glint && (
              <>
                <line
                  x1={s.x - s.r * 3.8}
                  y1={s.y}
                  x2={s.x + s.r * 3.8}
                  y2={s.y}
                  stroke="#E0F2FE"
                  strokeOpacity="0.55"
                  strokeWidth="0.9"
                  strokeLinecap="round"
                />
                <line
                  x1={s.x}
                  y1={s.y - s.r * 3.8}
                  x2={s.x}
                  y2={s.y + s.r * 3.8}
                  stroke="#E0F2FE"
                  strokeOpacity="0.55"
                  strokeWidth="0.9"
                  strokeLinecap="round"
                />
              </>
            )}
          </g>
        ))}
      </svg>
    </div>
  );
}

function OceanicReefLayer() {
  return (
    <div aria-hidden="true" className="pi-theme-backdrop pointer-events-none absolute inset-0 z-0 overflow-hidden select-none">
      {/* Sunlit shallow-sea mineral wash */}
      <div
        className="absolute inset-0"
        style={{
          background:
            "linear-gradient(180deg, rgba(178, 236, 234, 0.34) 0%, rgba(214, 244, 244, 0.14) 26%, rgba(250, 254, 254, 0) 56%)",
        }}
      />
      {/* Diagonal underwater caustic sunlight shafts & flowing sinusoidal tide ribbons */}
      <svg
        viewBox="0 0 1440 900"
        preserveAspectRatio="xMidYMid slice"
        className="absolute inset-0 h-full w-full"
      >
        <defs>
          <linearGradient id="ocean-ray-light" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stopColor="#67E8F9" stopOpacity="0.22" />
            <stop offset="55%" stopColor="#99F6E4" stopOpacity="0.08" />
            <stop offset="100%" stopColor="#FFFFFF" stopOpacity="0" />
          </linearGradient>
          <linearGradient id="ocean-wave-1" x1="0" y1="0" x2="1" y2="0">
            <stop offset="0%" stopColor="#5EEAD4" stopOpacity="0.18" />
            <stop offset="50%" stopColor="#7DD3FC" stopOpacity="0.14" />
            <stop offset="100%" stopColor="#99F6E4" stopOpacity="0.20" />
          </linearGradient>
          <linearGradient id="ocean-wave-2" x1="0" y1="0" x2="1" y2="0">
            <stop offset="0%" stopColor="#BAE6FD" stopOpacity="0.14" />
            <stop offset="50%" stopColor="#5EEAD4" stopOpacity="0.18" />
            <stop offset="100%" stopColor="#A5F3FC" stopOpacity="0.12" />
          </linearGradient>
          <filter id="ocean-ray-blur" x="-15%" y="-10%" width="130%" height="120%">
            <feGaussianBlur stdDeviation="16" />
          </filter>
        </defs>

        {/* Diagonal refracted sunlight shafts */}
        <g filter="url(#ocean-ray-blur)">
          <polygon points="860,-40 1010,-40 780,460 660,460" fill="url(#ocean-ray-light)" />
          <polygon points="1080,-40 1200,-40 990,420 900,420" fill="url(#ocean-ray-light)" />
          <polygon points="1240,-40 1350,-40 1180,380 1100,380" fill="url(#ocean-ray-light)" />
        </g>

        {/* Upper translucent tide ribbons */}
        <g className="pi-wave-sway-slow">
          <path
            d="M-80 118 C160 68 380 162 660 112 C940 62 1180 148 1520 96 L1520 0 L-80 0 Z"
            fill="url(#ocean-wave-1)"
          />
          <path
            d="M-80 118 C160 68 380 162 660 112 C940 62 1180 148 1520 96"
            fill="none"
            stroke="#0D9488"
            strokeOpacity="0.14"
            strokeWidth="1.2"
          />
        </g>

        {/* Secondary wave contour + gentle coastal bottom swell */}
        <g className="pi-wave-sway-alt">
          <path
            d="M-80 176 C220 132 480 214 780 160 C1060 110 1260 184 1520 142 L1520 0 L-80 0 Z"
            fill="url(#ocean-wave-2)"
          />
          <path
            d="M-80 176 C220 132 480 214 780 160 C1060 110 1260 184 1520 142"
            fill="none"
            stroke="#0284C7"
            strokeOpacity="0.11"
            strokeWidth="1"
          />
          <path
            d="M-80 828 C260 778 540 866 860 818 C1140 776 1320 834 1520 806 L1520 920 L-80 920 Z"
            fill="url(#ocean-wave-1)"
            opacity="0.58"
          />
          <path
            d="M-80 828 C260 778 540 866 860 818 C1140 776 1320 834 1520 806"
            fill="none"
            stroke="#0D9488"
            strokeOpacity="0.13"
            strokeWidth="1"
          />
        </g>
      </svg>
    </div>
  );
}

function OceanicAbyssLayer() {
  const motes = [
    { x: 170, y: 170, r: 1.9 },
    { x: 380, y: 118, r: 1.5 },
    { x: 640, y: 210, r: 1.4 },
    { x: 910, y: 148, r: 2.1 },
    { x: 1160, y: 240, r: 1.6 },
    { x: 260, y: 580, r: 1.7 },
    { x: 820, y: 520, r: 1.5 },
    { x: 1220, y: 640, r: 1.8 },
    { x: 490, y: 720, r: 1.4 },
  ];
  return (
    <div aria-hidden="true" className="pi-theme-backdrop pointer-events-none absolute inset-0 z-0 overflow-hidden select-none">
      <div
        className="absolute inset-0"
        style={{
          background:
            "linear-gradient(180deg, rgba(10, 48, 64, 0.78) 0%, rgba(8, 34, 48, 0.36) 44%, rgba(6, 21, 30, 0) 84%)",
        }}
      />
      <svg
        viewBox="0 0 1440 900"
        preserveAspectRatio="xMidYMid slice"
        className="absolute inset-0 h-full w-full"
      >
        <defs>
          <linearGradient id="abyss-ray" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stopColor="#2DD4BF" stopOpacity="0.17" />
            <stop offset="50%" stopColor="#0EA5E9" stopOpacity="0.06" />
            <stop offset="100%" stopColor="#07151D" stopOpacity="0" />
          </linearGradient>
          <linearGradient id="abyss-wave" x1="0" y1="0" x2="1" y2="0">
            <stop offset="0%" stopColor="#0EA5E9" stopOpacity="0.14" />
            <stop offset="50%" stopColor="#2DD4BF" stopOpacity="0.16" />
            <stop offset="100%" stopColor="#0284C7" stopOpacity="0.10" />
          </linearGradient>
          <filter id="abyss-blur" x="-15%" y="-10%" width="130%" height="120%">
            <feGaussianBlur stdDeviation="18" />
          </filter>
        </defs>

        {/* Descending underwater caustic light beams */}
        <g filter="url(#abyss-blur)">
          <polygon points="820,-30 980,-30 720,540 590,540" fill="url(#abyss-ray)" />
          <polygon points="1040,-30 1180,-30 950,490 840,490" fill="url(#abyss-ray)" />
          <polygon points="1220,-30 1340,-30 1160,440 1070,440" fill="url(#abyss-ray)" />
        </g>

        {/* Flowing deep-sea current contours */}
        <g className="pi-wave-sway-slow">
          <path
            d="M-80 792 C240 738 560 842 900 784 C1160 740 1340 806 1520 772 L1520 920 L-80 920 Z"
            fill="url(#abyss-wave)"
          />
          <path
            d="M-80 792 C240 738 560 842 900 784 C1160 740 1340 806 1520 772"
            fill="none"
            stroke="#3CD6C9"
            strokeOpacity="0.22"
            strokeWidth="1.2"
          />
        </g>

        {/* Bioluminescent plankton motes */}
        <g className="pi-starfield-breathe">
          {motes.map((m, idx) => (
            <g key={idx}>
              <circle cx={m.x} cy={m.y} r={m.r * 3.4} fill="#2DD4BF" fillOpacity="0.10" />
              <circle cx={m.x} cy={m.y} r={m.r} fill="#99F6E4" fillOpacity="0.82" />
            </g>
          ))}
        </g>
      </svg>
    </div>
  );
}

function TokyoDaylightLayer() {
  return (
    <div aria-hidden="true" className="pi-theme-backdrop pointer-events-none absolute inset-0 z-0 overflow-hidden select-none">
      {/* Crisp cool Tokyo twilight-morning indigo sky */}
      <div
        className="absolute inset-0"
        style={{
          background:
            "linear-gradient(180deg, rgba(196, 206, 248, 0.36) 0%, rgba(226, 230, 250, 0.16) 26%, rgba(250, 251, 253, 0) 56%)",
        }}
      />
      <svg
        viewBox="0 0 1440 900"
        preserveAspectRatio="xMidYMax slice"
        className="absolute inset-0 h-full w-full"
      >
        <defs>
          <linearGradient id="tokyo-day-beam" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stopColor="#818CF8" stopOpacity="0.16" />
            <stop offset="65%" stopColor="#A5B4FC" stopOpacity="0.05" />
            <stop offset="100%" stopColor="#FAFBFD" stopOpacity="0" />
          </linearGradient>
          <linearGradient id="tokyo-day-skyline" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stopColor="#6366F1" stopOpacity="0.11" />
            <stop offset="100%" stopColor="#818CF8" stopOpacity="0.02" />
          </linearGradient>
          <filter id="tokyo-day-blur" x="-15%" y="-10%" width="130%" height="120%">
            <feGaussianBlur stdDeviation="14" />
          </filter>
        </defs>

        {/* Crisp architectural diagonal daylight shafts from glass towers */}
        <g filter="url(#tokyo-day-blur)">
          <polygon points="140,-40 280,-40 500,420 390,420" fill="url(#tokyo-day-beam)" />
          <polygon points="360,-40 470,-40 660,380 570,380" fill="url(#tokyo-day-beam)" />
        </g>

        {/* Ultra-subtle fine architectural horizon perspective line */}
        <line x1="0" y1="762" x2="1440" y2="762" stroke="#6366F1" strokeOpacity="0.08" strokeWidth="1" />

        {/* Minimalist Tokyo skyline & tower spire silhouette along bottom horizon */}
        <path
          d="M0 900 L0 808 L64 808 L64 786 L128 786 L128 814 L182 814 L182 752 L238 752 L238 806 L310 806 L310 772 L366 772 L366 820 L460 820 L460 788 L528 788 L528 812 L620 812 L620 796 L710 796 L710 818 L830 818 L830 784 L896 784 L896 802 L942 802 L960 718 L966 676 L972 718 L990 802 L1042 802 L1042 748 L1098 748 L1098 798 L1196 798 L1196 762 L1264 762 L1264 804 L1342 804 L1342 778 L1404 778 L1404 812 L1440 812 L1440 900 Z"
          fill="url(#tokyo-day-skyline)"
        />
      </svg>
    </div>
  );
}

function TokyoMidnightLayer() {
  const rainStreaks = [
    { x: 140, y: 40, len: 68 },
    { x: 290, y: 120, len: 54 },
    { x: 460, y: 65, len: 74 },
    { x: 650, y: 150, len: 52 },
    { x: 840, y: 55, len: 66 },
    { x: 1030, y: 135, len: 60 },
    { x: 1210, y: 78, len: 72 },
    { x: 1340, y: 168, len: 50 },
  ];
  return (
    <div aria-hidden="true" className="pi-theme-backdrop pointer-events-none absolute inset-0 z-0 overflow-hidden select-none">
      {/* Midnight sky depth + soft horizontal neon city horizon glow along the lower edge */}
      <div
        className="absolute inset-0"
        style={{
          backgroundImage:
            "linear-gradient(180deg, rgba(24, 27, 52, 0.72) 0%, rgba(19, 20, 34, 0.18) 46%, rgba(19, 20, 31, 0) 76%), radial-gradient(65% 24% at 24% 96%, rgba(122, 162, 247, 0.22) 0%, transparent 74%), radial-gradient(60% 24% at 78% 96%, rgba(187, 154, 247, 0.22) 0%, rgba(247, 118, 142, 0.12) 48%, transparent 78%)",
        }}
      />
      <svg
        viewBox="0 0 1440 900"
        preserveAspectRatio="xMidYMax slice"
        className="absolute inset-0 h-full w-full"
      >
        <defs>
          <linearGradient id="tokyo-neon-col-blue" x1="0" y1="1" x2="0" y2="0">
            <stop offset="0%" stopColor="#7AA2F7" stopOpacity="0.16" />
            <stop offset="100%" stopColor="#7AA2F7" stopOpacity="0" />
          </linearGradient>
          <linearGradient id="tokyo-neon-col-violet" x1="0" y1="1" x2="0" y2="0">
            <stop offset="0%" stopColor="#BB9AF7" stopOpacity="0.16" />
            <stop offset="100%" stopColor="#BB9AF7" stopOpacity="0" />
          </linearGradient>
          <linearGradient id="tokyo-neon-col-rose" x1="0" y1="1" x2="0" y2="0">
            <stop offset="0%" stopColor="#F7768E" stopOpacity="0.13" />
            <stop offset="100%" stopColor="#F7768E" stopOpacity="0" />
          </linearGradient>
          <filter id="tokyo-neon-blur" x="-20%" y="-10%" width="140%" height="120%">
            <feGaussianBlur stdDeviation="22" />
          </filter>
        </defs>

        {/* Soft rising vertical neon light mist columns behind the skyline */}
        <g filter="url(#tokyo-neon-blur)">
          <rect x="160" y="540" width="130" height="360" fill="url(#tokyo-neon-col-blue)" />
          <rect x="920" y="520" width="150" height="380" fill="url(#tokyo-neon-col-violet)" />
          <rect x="1080" y="570" width="110" height="330" fill="url(#tokyo-neon-col-rose)" />
        </g>

        {/* Gossamer diagonal midnight rain streaks */}
        <g className="pi-rain-shimmer">
          {rainStreaks.map((r, idx) => (
            <line
              key={idx}
              x1={r.x}
              y1={r.y}
              x2={r.x - r.len * 0.22}
              y2={r.y + r.len}
              stroke={idx % 2 === 0 ? "#7AA2F7" : "#BB9AF7"}
              strokeOpacity="0.22"
              strokeWidth="1"
              strokeLinecap="round"
            />
          ))}
        </g>

        {/* Distant minimalist Tokyo skyline + Tokyo Tower spire backlit by neon horizon */}
        <path
          d="M0 900 L0 806 L64 806 L64 784 L128 784 L128 812 L182 812 L182 748 L238 748 L238 804 L310 804 L310 770 L366 770 L366 818 L460 818 L460 786 L528 786 L528 810 L620 810 L620 794 L710 794 L710 816 L830 816 L830 782 L896 782 L896 800 L942 800 L960 714 L966 672 L972 714 L990 800 L1042 800 L1042 744 L1098 744 L1098 796 L1196 796 L1196 760 L1264 760 L1264 802 L1342 802 L1342 776 L1404 776 L1404 810 L1440 810 L1440 900 Z"
          fill="#0B0D18"
          fillOpacity="0.60"
        />
        {/* Tiny warm spire beacon + subtle skyscraper rim light */}
        <circle cx="966" cy="672" r="2.2" fill="#F7768E" fillOpacity="0.78" />
        <line x1="182" y1="748" x2="238" y2="748" stroke="#7AA2F7" strokeOpacity="0.34" strokeWidth="1" />
        <line x1="1042" y1="744" x2="1098" y2="744" stroke="#BB9AF7" strokeOpacity="0.34" strokeWidth="1" />
      </svg>
    </div>
  );
}
