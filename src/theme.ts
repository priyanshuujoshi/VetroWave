export type ThemePresetId =
  | "golden-gate"
  | "album-art"
  | "pacific-mist"
  | "midnight-aurora"
  | "rosewood"
  | "obsidian"
  | "custom";

export interface ThemePalette {
  primary: string;
  secondary: string;
  deep: string;
}

export interface ThemePreset {
  id: ThemePresetId;
  name: string;
  description: string;
  palette: ThemePalette;
}

export const THEME_PRESETS: ThemePreset[] = [
  {
    id: "golden-gate",
    name: "Golden Gate",
    description: "macOS 27 sunset coral, amber & Pacific bay",
    palette: {
      primary: "#ff5a36",
      secondary: "#f59e0b",
      deep: "#153257",
    },
  },
  {
    id: "album-art",
    name: "Album Art",
    description: "Matches the playing song's cover colors",
    palette: {
      primary: "#ff5a36",
      secondary: "#60a5fa",
      deep: "#1b2845",
    },
  },
  {
    id: "pacific-mist",
    name: "Pacific Mist",
    description: "Cool coastal cyan & deep ocean blue",
    palette: {
      primary: "#38bdf8",
      secondary: "#818cf8",
      deep: "#0f2c4c",
    },
  },
  {
    id: "midnight-aurora",
    name: "Midnight Aurora",
    description: "Electric emerald & twilight violet",
    palette: {
      primary: "#34d399",
      secondary: "#a855f7",
      deep: "#192244",
    },
  },
  {
    id: "rosewood",
    name: "Rosewood",
    description: "Velvet crimson & warm magenta",
    palette: {
      primary: "#fb7185",
      secondary: "#c084fc",
      deep: "#381837",
    },
  },
  {
    id: "obsidian",
    name: "Obsidian",
    description: "Clean monochrome silver & slate",
    palette: {
      primary: "#e2e8f0",
      secondary: "#94a3b8",
      deep: "#181c26",
    },
  },
];

export interface ThemeSettings {
  presetId: ThemePresetId;
  followAlbumArt: boolean;
  customPrimary: string;
  customSecondary: string;
  customDeep: string;
  glassClarity: number; // 0..100
  glassOpacity: number; // 0..100
}

const STORAGE_KEY = "ytms_theme_settings_v1";

export const DEFAULT_THEME_SETTINGS: ThemeSettings = {
  presetId: "golden-gate",
  followAlbumArt: false,
  customPrimary: "#ff5a36",
  customSecondary: "#f59e0b",
  customDeep: "#153257",
  glassClarity: 88,
  glassOpacity: 25,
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

        resolve({ primary, secondary, deep });
      } catch (e) {
        reject(e);
      }
    };
    img.onerror = () => reject(new Error("failed to load thumbnail image"));
    img.src = dataUrl;
  });
}
