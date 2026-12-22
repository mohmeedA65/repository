import type { AppLanguage, AppThemeMode, AppThemeStyle } from '../types/studio';

export interface ThemePaletteMeta {
  id: AppThemeStyle;
  ar: string;
  en: string;
  swatch: string;
  previewBg: string;
}

export const STUDIO_THEME_PALETTES: ThemePaletteMeta[] = [
  { id: 'OBSIDIAN_GOLD', ar: 'الفخامة الذهبية', en: 'Obsidian Gold', swatch: '#C9A45C', previewBg: '#111113' },
  { id: 'ROYAL_SAPPHIRE', ar: 'الياقوت الملكي', en: 'Royal Sapphire', swatch: '#60A5FA', previewBg: '#0B1220' },
  { id: 'EMERALD_VELVET', ar: 'المخمل الزمردي', en: 'Emerald Velvet', swatch: '#34D399', previewBg: '#0A1612' },
  { id: 'ROSE_CHAMPAGNE', ar: 'الورد الشامبانيا', en: 'Rose Champagne', swatch: '#F29CB0', previewBg: '#170E12' },
  { id: 'AMETHYST_LUXE', ar: 'الجمشت الفاخر', en: 'Amethyst Luxe', swatch: '#A78BFA', previewBg: '#110D1B' },
];

interface PaletteVars {
  bg: string;
  surface: string;
  surface2: string;
  border: string;
  ink: string;
  muted: string;
  accent: string;
  onAccent: string;
  accentSoft: string;
  onAccentSoft: string;
  heroStart: string;
  heroEnd: string;
  heroAccent: string;
  emerald: string;
  emeraldSoft: string;
  amber: string;
  amberSoft: string;
  crimson: string;
  crimsonSoft: string;
  indigo: string;
  indigoSoft: string;
  glass: string;
}

const LIGHT_SEMANTICS = {
  ink: '#18181B',
  muted: '#52525B',
  emerald: '#1F6F50',
  emeraldSoft: '#DDF3E8',
  amber: '#B45309',
  amberSoft: '#FEF3C7',
  crimson: '#991B1B',
  crimsonSoft: '#FEE2E2',
  indigo: '#3730A3',
  indigoSoft: '#E0E7FF',
  glass: 'rgba(255, 255, 255, 0.86)',
};

const DARK_SEMANTICS = {
  ink: '#F4F3EE',
  muted: '#A1A1AA',
  emerald: '#6EE7B7',
  emeraldSoft: '#133A2C',
  amber: '#FCD34D',
  amberSoft: '#3E2B0D',
  crimson: '#FCA5A5',
  crimsonSoft: '#451618',
  indigo: '#A5B4FC',
  indigoSoft: '#23254D',
  glass: 'rgba(22, 22, 26, 0.86)',
};

export function resolvePaletteVars(style: AppThemeStyle, dark: boolean): PaletteVars {
  const sem = dark ? DARK_SEMANTICS : LIGHT_SEMANTICS;
  switch (style) {
    case 'ROYAL_SAPPHIRE':
      return dark
        ? {
            ...sem,
            bg: '#0B1220',
            surface: '#131D31',
            surface2: '#1C2942',
            border: '#283856',
            accent: '#60A5FA',
            onAccent: '#0B1220',
            accentSoft: '#1E3A5F',
            onAccentSoft: '#DBEAFE',
            heroStart: '#0F1B33',
            heroEnd: '#1C2E4F',
            heroAccent: '#60A5FA',
            glass: 'rgba(11, 18, 32, 0.88)',
          }
        : {
            ...sem,
            bg: '#F3F6FC',
            surface: '#FFFFFF',
            surface2: '#E4ECF7',
            border: '#D0DDF0',
            accent: '#2563EB',
            onAccent: '#FFFFFF',
            accentSoft: '#DBEAFE',
            onAccentSoft: '#172554',
            heroStart: '#0F1B33',
            heroEnd: '#1C2E4F',
            heroAccent: '#60A5FA',
            glass: 'rgba(243, 246, 252, 0.88)',
          };
    case 'EMERALD_VELVET':
      return dark
        ? {
            ...sem,
            bg: '#0A1612',
            surface: '#12231D',
            surface2: '#1B322A',
            border: '#27453A',
            accent: '#34D399',
            onAccent: '#0A1612',
            accentSoft: '#124034',
            onAccentSoft: '#D1FAE5',
            heroStart: '#0D241C',
            heroEnd: '#173A2E',
            heroAccent: '#34D399',
            glass: 'rgba(10, 22, 18, 0.88)',
          }
        : {
            ...sem,
            bg: '#F2F9F6',
            surface: '#FFFFFF',
            surface2: '#E2EFE9',
            border: '#CDE2D8',
            accent: '#0F766E',
            onAccent: '#FFFFFF',
            accentSoft: '#CCFBF1',
            onAccentSoft: '#0B3B36',
            heroStart: '#0D241C',
            heroEnd: '#173A2E',
            heroAccent: '#34D399',
            glass: 'rgba(242, 249, 246, 0.88)',
          };
    case 'ROSE_CHAMPAGNE':
      return dark
        ? {
            ...sem,
            bg: '#170E12',
            surface: '#24161C',
            surface2: '#322028',
            border: '#472E39',
            accent: '#F29CB0',
            onAccent: '#170E12',
            accentSoft: '#4D2332',
            onAccentSoft: '#FDE8EE',
            heroStart: '#2A141D',
            heroEnd: '#42202E',
            heroAccent: '#F29CB0',
            glass: 'rgba(23, 14, 18, 0.88)',
          }
        : {
            ...sem,
            bg: '#FCF5F7',
            surface: '#FFFFFF',
            surface2: '#F4E6EA',
            border: '#E9D3DA',
            accent: '#BE5B72',
            onAccent: '#FFFFFF',
            accentSoft: '#FCE7ED',
            onAccentSoft: '#4C1625',
            heroStart: '#2A141D',
            heroEnd: '#42202E',
            heroAccent: '#F29CB0',
            glass: 'rgba(252, 245, 247, 0.88)',
          };
    case 'AMETHYST_LUXE':
      return dark
        ? {
            ...sem,
            bg: '#110D1B',
            surface: '#1B152B',
            surface2: '#271F3D',
            border: '#372C54',
            accent: '#A78BFA',
            onAccent: '#110D1B',
            accentSoft: '#33235C',
            onAccentSoft: '#EDE9FE',
            heroStart: '#1C1333',
            heroEnd: '#2E2152',
            heroAccent: '#A78BFA',
            glass: 'rgba(17, 13, 27, 0.88)',
          }
        : {
            ...sem,
            bg: '#F6F4FC',
            surface: '#FFFFFF',
            surface2: '#EBE6F7',
            border: '#D9D0EE',
            accent: '#7C3AED',
            onAccent: '#FFFFFF',
            accentSoft: '#EDE9FE',
            onAccentSoft: '#2E1065',
            heroStart: '#1C1333',
            heroEnd: '#2E2152',
            heroAccent: '#A78BFA',
            glass: 'rgba(246, 244, 252, 0.88)',
          };
    case 'OBSIDIAN_GOLD':
    default:
      return dark
        ? {
            ...sem,
            bg: '#111113',
            surface: '#1A1A1E',
            surface2: '#25252B',
            border: '#32323A',
            accent: '#C9A45C',
            onAccent: '#18181B',
            accentSoft: '#3B2E14',
            onAccentSoft: '#F3DDA9',
            heroStart: '#18181B',
            heroEnd: '#27272A',
            heroAccent: '#C9A45C',
            glass: 'rgba(17, 17, 19, 0.88)',
          }
        : {
            ...sem,
            bg: '#F3F3F5',
            surface: '#FFFFFF',
            surface2: '#E9E9ED',
            border: '#E1E1E6',
            accent: '#C9A45C',
            onAccent: '#18181B',
            accentSoft: '#F6EDD9',
            onAccentSoft: '#3E2D0B',
            heroStart: '#18181B',
            heroEnd: '#27272A',
            heroAccent: '#C9A45C',
            glass: 'rgba(243, 243, 245, 0.86)',
          };
  }
}

/** The accent for text and icons: gold and rose are too pale to read on white, so they go darker there. */
function accentInk(style: AppThemeStyle, dark: boolean, accent: string): string {
  if (dark) return accent;
  if (style === 'OBSIDIAN_GOLD') return '#856319';
  if (style === 'ROSE_CHAMPAGNE') return '#A8445D';
  return accent;
}

export function applyDocumentTheme(style: AppThemeStyle, mode: AppThemeMode, lang: AppLanguage): boolean {
  const prefersDark =
    typeof window !== 'undefined' && window.matchMedia?.('(prefers-color-scheme: dark)').matches;
  const dark = mode === 'DARK' ? true : mode === 'LIGHT' ? false : prefersDark;
  const vars = resolvePaletteVars(style, dark);
  const root = document.documentElement;
  root.dir = lang === 'en' ? 'ltr' : 'rtl';
  root.lang = lang;
  root.dataset.theme = dark ? 'dark' : 'light';
  const cssMap: Record<string, string> = {
    '--bg': vars.bg,
    '--surface': vars.surface,
    '--surface-2': vars.surface2,
    '--border': vars.border,
    '--ink': vars.ink,
    '--muted': vars.muted,
    '--accent': vars.accent,
    '--accent-ink': accentInk(style, dark, vars.accent),
    '--on-accent': vars.onAccent,
    '--accent-soft': vars.accentSoft,
    '--on-accent-soft': vars.onAccentSoft,
    '--hero-start': vars.heroStart,
    '--hero-end': vars.heroEnd,
    '--hero-accent': vars.heroAccent,
    '--emerald': vars.emerald,
    '--emerald-soft': vars.emeraldSoft,
    '--amber': vars.amber,
    '--amber-soft': vars.amberSoft,
    '--crimson': vars.crimson,
    '--crimson-soft': vars.crimsonSoft,
    '--indigo': vars.indigo,
    '--indigo-soft': vars.indigoSoft,
    '--glass': vars.glass,
  };
  for (const [k, v] of Object.entries(cssMap)) {
    root.style.setProperty(k, v);
  }
  const metaTheme = document.querySelector('meta[name="theme-color"]');
  if (metaTheme) {
    metaTheme.setAttribute('content', vars.bg);
  }
  return dark;
}

const PREFS_STYLE_KEY = 'farouk_studio_theme_style';
const PREFS_MODE_KEY = 'farouk_studio_theme_mode';
const PREFS_LANG_KEY = 'farouk_studio_lang';

export function loadSavedPreferences(): {
  style: AppThemeStyle;
  mode: AppThemeMode;
  lang: AppLanguage;
} {
  try {
    const rawStyle = localStorage.getItem(PREFS_STYLE_KEY) as AppThemeStyle | null;
    const rawMode = localStorage.getItem(PREFS_MODE_KEY) as AppThemeMode | null;
    const rawLang = localStorage.getItem(PREFS_LANG_KEY) as AppLanguage | null;
    const style = STUDIO_THEME_PALETTES.some((p) => p.id === rawStyle) ? (rawStyle as AppThemeStyle) : 'OBSIDIAN_GOLD';
    const mode = rawMode === 'DARK' || rawMode === 'LIGHT' || rawMode === 'SYSTEM' ? rawMode : 'SYSTEM';
    const lang = rawLang === 'en' ? 'en' : 'ar';
    return { style, mode, lang };
  } catch {
    return { style: 'OBSIDIAN_GOLD', mode: 'SYSTEM', lang: 'ar' };
  }
}

export function savePreferences(style: AppThemeStyle, mode: AppThemeMode, lang: AppLanguage): void {
  try {
    localStorage.setItem(PREFS_STYLE_KEY, style);
    localStorage.setItem(PREFS_MODE_KEY, mode);
    localStorage.setItem(PREFS_LANG_KEY, lang);
  } catch {
    // Ignore storage quota / private mode
  }
}
