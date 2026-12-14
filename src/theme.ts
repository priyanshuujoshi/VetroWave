export type ThemeMode = "dark" | "light";
export type GlassMode = "clear" | "frosted" | "off";

export type ThemePresetId =
  | "ytms-classic"
  | "cobalt-sky"
  | "deep-midnight"
  | "ocean-sapphire"
  | "golden-gate"
  | "pacific-teal"
  | "violet-dusk"
  | "crimson-velvet"
  | "emerald-night"
  | "obsidian"
  | "album-art"
  | "sakura-rose"
  | "frost-white"
  | "sky-porcelain"
  | "lavender-mist"
  | "custom";

export interface ThemePalette {
  primary: string;
  secondary: string;
  deep: string;
  mode: ThemeMode;
}

export interface ThemePreset {
  id: ThemePresetId;
  name: string;
  description: string;
  palette: ThemePalette;
}

export const THEME_PRESETS: ThemePreset[] = [
  {
    id: "ytms-classic",
    name: "ytms Classic",
    description: "Soft sky glow fading through deep navy to obsidian black",
    palette: {
      primary: "#ff3b30",
      secondary: "#38bdf8",
      deep: "#0d2244",
      mode: "dark",
    },
  },
  {
    id: "cobalt-sky",
    name: "Cobalt Sky",
    description: "Light sky blue blending into deep sapphire & charcoal black",
    palette: {
      primary: "#3b82f6",
      secondary: "#60a5fa",
      deep: "#0b2454",
      mode: "dark",
    },
  },
  {
    id: "deep-midnight",
    name: "Deep Navy",
    description: "Ice azure fading smoothly into midnight navy & black",
    palette: {
      primary: "#2563eb",
      secondary: "#93c5fd",
      deep: "#071638",
      mode: "dark",
    },
  },
  {
    id: "ocean-sapphire",
    name: "Ocean Slate",
    description: "Cool arctic blue through stormy slate into obsidian",
    palette: {
      primary: "#0ea5e9",
      secondary: "#7dd3fc",
      deep: "#0e293d",
      mode: "dark",
    },
  },
  {
    id: "golden-gate",
    name: "Golden Gate",
    description: "Coral horizon blending through bay indigo & charcoal",
    palette: {
      primary: "#ff453a",
      secondary: "#38bdf8",
      deep: "#12213d",
      mode: "dark",
    },
  },
  {
    id: "pacific-teal",
    name: "Pacific Teal",
    description: "Seafoam cyan fading through deep pine & black",
    palette: {
      primary: "#14b8a6",
      secondary: "#5eead4",
      deep: "#0b2c33",
      mode: "dark",
    },
  },
  {
    id: "violet-dusk",
    name: "Violet Dusk",
    description: "Orchid twilight melting into deep plum & charcoal",
    palette: {
      primary: "#a855f7",
      secondary: "#c4b5fd",
      deep: "#1e133b",
      mode: "dark",
    },
  },
  {
    id: "crimson-velvet",
    name: "Crimson Velvet",
    description: "Ruby glow through deep wine & studio black",
    palette: {
      primary: "#f43f5e",
      secondary: "#fda4af",
      deep: "#361121",
      mode: "dark",
    },
  },
  {
    id: "emerald-night",
    name: "Emerald Night",
    description: "Soft mint blending into forest slate & pure black",
    palette: {
      primary: "#10b981",
      secondary: "#6ee7b7",
      deep: "#0b2b22",
      mode: "dark",
    },
  },
  {
    id: "obsidian",
    name: "Obsidian Studio",
    description: "Mist silver through gunmetal slate to pure black",
    palette: {
      primary: "#ff3b30",
      secondary: "#94a3b8",
      deep: "#1a202c",
      mode: "dark",
    },
  },
  {
    id: "sakura-rose",
    name: "Sakura Pink",
    description: "Light rose-blossom petal blending cleanly to white",
    palette: {
      primary: "#ec4899",
      secondary: "#f9a8d4",
      deep: "#fff0f6",
      mode: "light",
    },
  },
  {
    id: "frost-white",
    name: "Pure Frost",
    description: "Clean icy white & subtle silver frost glass",
    palette: {
      primary: "#ff3b30",
      secondary: "#cbd5e1",
      deep: "#f8fafc",
      mode: "light",
    },
  },
  {
    id: "sky-porcelain",
    name: "Sky White",
    description: "Airy morning sky tint fading into porcelain white",
    palette: {
      primary: "#2563eb",
      secondary: "#bae6fd",
      deep: "#f0f9ff",
      mode: "light",
    },
  },
  {
    id: "lavender-mist",
    name: "Lavender Mist",
    description: "Pastel lilac & soft blush melting into white",
    palette: {
      primary: "#8b5cf6",
      secondary: "#e9d5ff",
      deep: "#faf5ff",
      mode: "light",
    },
  },
  {
    id: "album-art",
    name: "Album Art",
    description: "Living colors blended smoothly from current song",
    palette: {
      primary: "#ff3b30",
      secondary: "#38bdf8",
      deep: "#0d2244",
      mode: "dark",
    },
  },
];

export type PlayerStyle = "auto" | "toolbar" | "floating" | "sidebar";

export interface ThemeSettings {
  presetId: ThemePresetId;
  followAlbumArt: boolean;
  customPrimary: string;
  customSecondary: string;
  customDeep: string;
  customMode: ThemeMode;
  glassMode: GlassMode;
  glassClarity: number; // 0..100
  glassOpacity: number; // 0..100
  playerStyle: PlayerStyle;
  liquidGlass: boolean;
}

const STORAGE_KEY = "ytms_theme_settings_v3";

export const DEFAULT_THEME_SETTINGS: ThemeSettings = {
  presetId: "ytms-classic",
  followAlbumArt: false,
  customPrimary: "#ff3b30",
  customSecondary: "#38bdf8",
  customDeep: "#0d2244",
  customMode: "dark",
  glassMode: "frosted",
  glassClarity: 88,
  glassOpacity: 28,
  playerStyle: "auto",
  liquidGlass: true,
};

export function loadThemeSettings(): ThemeSettings {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (!raw) return DEFAULT_THEME_SETTINGS;
    return { ...DEFAULT_THEME_SETTINGS, ...JSON.parse(raw) };
  } catch {
    return DEFAULT_THEME_SETTINGS;
  }
}

export function saveThemeSettings(settings: ThemeSettings): void {
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(settings));
  } catch {
    // ignore storage errors
  }
}

export function hexToRgb(hex: string): { r: number; g: number; b: number } {
  const clean = hex.replace("#", "").trim();
  const full =
    clean.length === 3
      ? clean
          .split("")
          .map((c) => c + c)
          .join("")
      : clean.padEnd(6, "0").slice(0, 6);
  const num = Number.parseInt(full, 16);
  if (Number.isNaN(num)) return { r: 255, g: 90, b: 54 };
  return {
    r: (num >> 16) & 255,
    g: (num >> 8) & 255,
    b: num & 255,
  };
}

function rgbToHex(r: number, g: number, b: number): string {
  const clamp = (n: number) => Math.max(0, Math.min(255, Math.round(n)));
  return (
    "#" +
    [clamp(r), clamp(g), clamp(b)]
      .map((n) => n.toString(16).padStart(2, "0"))
      .join("")
  );
}

function rgbToHsl(r: number, g: number, b: number): [number, number, number] {
  const rn = r / 255;
  const gn = g / 255;
  const bn = b / 255;
  const max = Math.max(rn, gn, bn);
  const min = Math.min(rn, gn, bn);
  const l = (max + min) / 2;
  if (max === min) return [0, 0, l];
  const d = max - min;
  const s = l > 0.5 ? d / (2 - max - min) : d / (max + min);
  let h = 0;
  if (max === rn) h = (gn - bn) / d + (gn < bn ? 6 : 0);
  else if (max === gn) h = (bn - rn) / d + 2;
  else h = (rn - gn) / d + 4;
  return [h / 6, s, l];
}

function hslToRgb(h: number, s: number, l: number): [number, number, number] {
  if (s === 0) {
    const v = Math.round(l * 255);
    return [v, v, v];
  }
  const hue2rgb = (p: number, q: number, t: number) => {
    let tt = t;
    if (tt < 0) tt += 1;
    if (tt > 1) tt -= 1;
    if (tt < 1 / 6) return p + (q - p) * 6 * tt;
    if (tt < 1 / 2) return q;
    if (tt < 2 / 3) return p + (q - p) * (2 / 3 - tt) * 6;
    return p;
  };
  const q = l < 0.5 ? l * (1 + s) : l + s - l * s;
  const p = 2 * l - q;
  return [
    Math.round(hue2rgb(p, q, h + 1 / 3) * 255),
    Math.round(hue2rgb(p, q, h) * 255),
    Math.round(hue2rgb(p, q, h - 1 / 3) * 255),
  ];
}

function boostColor(r: number, g: number, b: number, minL: number, maxL: number, minS: number): string {
  const [h, s, l] = rgbToHsl(r, g, b);
  const nextS = Math.max(s, minS);
  const nextL = Math.max(minL, Math.min(maxL, l));
  const [nr, ng, nb] = hslToRgb(h, nextS, nextL);
  return rgbToHex(nr, ng, nb);
}

/**
 * Samples vibrant primary, secondary, and deep ambient colors from a base64 image data URL.
 */
export async function extractPaletteFromDataUrl(dataUrl: string): Promise<ThemePalette> {
  return new Promise((resolve, reject) => {
    const img = new Image();
    img.onload = () => {
      try {
        const size = 24;
        const canvas = document.createElement("canvas");
        canvas.width = size;
        canvas.height = size;
        const ctx = canvas.getContext("2d");
        if (!ctx) {
          reject(new Error("no 2d context"));
          return;
        }
        ctx.drawImage(img, 0, 0, size, size);
        const { data } = ctx.getImageData(0, 0, size, size);

        // Quantize into 12 hue buckets + collect average color
        const buckets = Array.from({ length: 12 }, () => ({
          weight: 0,
          r: 0,
          g: 0,
          b: 0,
        }));
        let sumR = 0;
        let sumG = 0;
        let sumB = 0;
        let count = 0;

        for (let i = 0; i < data.length; i += 4) {
          const r = data[i];
          const g = data[i + 1];
          const b = data[i + 2];
          const a = data[i + 3];
          if (a < 128) continue;
          sumR += r;
          sumG += g;
          sumB += b;
          count++;

          const [h, s, l] = rgbToHsl(r, g, b);
          if (l < 0.08 || l > 0.92) continue;
          const weight = 0.25 + s * 2.2 * (1 - Math.abs(l - 0.52));
          const bucket = Math.min(11, Math.floor(h * 12));
          buckets[bucket].weight += weight;
          buckets[bucket].r += r * weight;
          buckets[bucket].g += g * weight;
          buckets[bucket].b += b * weight;
        }

        const sorted = buckets
          .filter((b) => b.weight > 0)
          .sort((a, b) => b.weight - a.weight);

        if (sorted.length === 0 || count === 0) {
          resolve(THEME_PRESETS[0].palette);
          return;
        }

        const p = sorted[0];
        const pr = p.r / p.weight;
        const pg = p.g / p.weight;
        const pb = p.b / p.weight;
        const primary = boostColor(pr, pg, pb, 0.52, 0.66, 0.58);

        // Pick a second distinct color if available, otherwise shift primary slightly
        const sBucket =
          sorted.find((b) => {
            const dr = b.r / b.weight - pr;
            const dg = b.g / b.weight - pg;
            const db = b.b / b.weight - pb;
            return Math.hypot(dr, dg, db) > 55;
          }) ?? sorted[1] ?? p;

        const secondary = boostColor(
          sBucket.r / sBucket.weight,
          sBucket.g / sBucket.weight,
          sBucket.b / sBucket.weight,
          0.48,
          0.64,
          0.5
        );

        const avgR = sumR / count;
        const avgG = sumG / count;
        const avgB = sumB / count;
        const deep = boostColor(avgR, avgG, avgB, 0.16, 0.28, 0.38);

        resolve({ primary, secondary, deep, mode: "dark" });
      } catch (e) {
        reject(e);
      }
    };
    img.onerror = () => reject(new Error("failed to load thumbnail image"));
    img.src = dataUrl;
  });
}
