import type { FontChoice, HighlightColorKey, ReadingTheme } from '../data/models';

export interface HighlightPigment {
  key: HighlightColorKey;
  label: string;
  wash: string;
  pen: string;
  swatch: string;
}

export interface BsbPalette {
  theme: ReadingTheme;
  label: string;
  shortLabel: string;
  isDark: boolean;
  paper: string;
  desk: string;
  cover: string;
  surface: string;
  surfaceSubtle: string;
  ink: string;
  inkSecondary: string;
  inkMuted: string;
  hairline: string;
  accent: string;
  accentSubtle: string;
  selectionBg: string;
  goldLeaf: string;
  highlights: Record<HighlightColorKey, HighlightPigment>;
}

function lightHighlights(hc: boolean): Record<HighlightColorKey, HighlightPigment> {
  return {
    OCHRE: {
      key: 'OCHRE',
      label: 'Ochre',
      wash: hc ? 'rgba(214, 167, 58, 0.34)' : 'rgba(209, 163, 71, 0.24)',
      pen: '#9E7018',
      swatch: '#C2922E',
    },
    SAGE: {
      key: 'SAGE',
      label: 'Sage',
      wash: hc ? 'rgba(94, 140, 98, 0.30)' : 'rgba(107, 142, 110, 0.22)',
      pen: '#3E6B43',
      swatch: '#5D8561',
    },
    SLATE: {
      key: 'SLATE',
      label: 'Slate',
      wash: hc ? 'rgba(86, 117, 148, 0.30)' : 'rgba(91, 120, 148, 0.21)',
      pen: '#365573',
      swatch: '#53728F',
    },
    ROSE: {
      key: 'ROSE',
      label: 'Rose',
      wash: hc ? 'rgba(168, 92, 92, 0.28)' : 'rgba(166, 98, 98, 0.21)',
      pen: '#8C3E3E',
      swatch: '#A35858',
    },
  };
}

function darkHighlights(hc: boolean): Record<HighlightColorKey, HighlightPigment> {
  return {
    OCHRE: {
      key: 'OCHRE',
      label: 'Ochre',
      wash: hc ? 'rgba(201, 156, 59, 0.30)' : 'rgba(184, 141, 53, 0.24)',
      pen: '#D9AE54',
      swatch: '#C99D42',
    },
    SAGE: {
      key: 'SAGE',
      label: 'Sage',
      wash: hc ? 'rgba(110, 158, 114, 0.30)' : 'rgba(94, 138, 99, 0.24)',
      pen: '#8BB88F',
      swatch: '#77A37B',
    },
    SLATE: {
      key: 'SLATE',
      label: 'Slate',
      wash: hc ? 'rgba(104, 142, 179, 0.30)' : 'rgba(91, 127, 161, 0.24)',
      pen: '#8FB0CF',
      swatch: '#799BBD',
    },
    ROSE: {
      key: 'ROSE',
      label: 'Rose',
      wash: hc ? 'rgba(186, 111, 111, 0.30)' : 'rgba(166, 96, 96, 0.24)',
      pen: '#D48B8B',
      swatch: '#C47A7A',
    },
  };
}

export const PALETTES: Record<ReadingTheme, BsbPalette> = {
  WARM_CREAM: {
    theme: 'WARM_CREAM',
    label: 'Archival Cream',
    shortLabel: 'Cream',
    isDark: false,
    paper: '#F6F1E6',
    desk: '#E6DDD0',
    cover: '#3A2A22',
    surface: '#EDE6D6',
    surfaceSubtle: '#F1EBDD',
    ink: '#231F1A',
    inkSecondary: '#665D50',
    inkMuted: '#8A8070',
    hairline: '#DAD0BC',
    accent: '#8A3B2C',
    accentSubtle: 'rgba(138, 59, 44, 0.12)',
    selectionBg: 'rgba(138, 59, 44, 0.22)',
    goldLeaf: '#B68D40',
    highlights: lightHighlights(false),
  },
  MUTED_STONE: {
    theme: 'MUTED_STONE',
    label: 'Muted Stone',
    shortLabel: 'Stone',
    isDark: false,
    paper: '#EBE8E0',
    desk: '#D9D5CB',
    cover: '#32302C',
    surface: '#E0DCD2',
    surfaceSubtle: '#E5E2D9',
    ink: '#242320',
    inkSecondary: '#5D5A52',
    inkMuted: '#7D7970',
    hairline: '#CEC9BD',
    accent: '#7E3A2D',
    accentSubtle: 'rgba(126, 58, 45, 0.12)',
    selectionBg: 'rgba(126, 58, 45, 0.20)',
    goldLeaf: '#A6884A',
    highlights: lightHighlights(false),
  },
  SAGE_GREEN: {
    theme: 'SAGE_GREEN',
    label: 'Sage Green',
    shortLabel: 'Sage',
    isDark: false,
    paper: '#E6ECE4',
    desk: '#D3DDD0',
    cover: '#253328',
    surface: '#D9E2D7',
    surfaceSubtle: '#DFE7DD',
    ink: '#1F2620',
    inkSecondary: '#4F5D51',
    inkMuted: '#6F7D71',
    hairline: '#C2CEC0',
    accent: '#7A382B',
    accentSubtle: 'rgba(122, 56, 43, 0.12)',
    selectionBg: 'rgba(122, 56, 43, 0.20)',
    goldLeaf: '#9C8A4B',
    highlights: lightHighlights(false),
  },
  SOFT_CHARCOAL: {
    theme: 'SOFT_CHARCOAL',
    label: 'Soft Charcoal',
    shortLabel: 'Charcoal',
    isDark: true,
    paper: '#1C1B19',
    desk: '#121110',
    cover: '#2C241E',
    surface: '#252320',
    surfaceSubtle: '#211F1C',
    ink: '#E6DFD3',
    inkSecondary: '#A79E8F',
    inkMuted: '#7D7568',
    hairline: '#36322D',
    accent: '#D47B6A',
    accentSubtle: 'rgba(212, 123, 106, 0.15)',
    selectionBg: 'rgba(212, 123, 106, 0.23)',
    goldLeaf: '#C7A258',
    highlights: darkHighlights(false),
  },
  DARK_BLUE: {
    theme: 'DARK_BLUE',
    label: 'Dark Blue',
    shortLabel: 'Navy',
    isDark: true,
    paper: '#131A24',
    desk: '#0B1017',
    cover: '#1C2636',
    surface: '#1B2432',
    surfaceSubtle: '#17202C',
    ink: '#E2E6EC',
    inkSecondary: '#9AA7B8',
    inkMuted: '#707D8F',
    hairline: '#2A3648',
    accent: '#DC8675',
    accentSubtle: 'rgba(220, 134, 117, 0.15)',
    selectionBg: 'rgba(220, 134, 117, 0.23)',
    goldLeaf: '#C8A96A',
    highlights: darkHighlights(false),
  },
  AMOLED_DARK: {
    theme: 'AMOLED_DARK',
    label: 'AMOLED Night',
    shortLabel: 'AMOLED',
    isDark: true,
    paper: '#050505',
    desk: '#000000',
    cover: '#151412',
    surface: '#121212',
    surfaceSubtle: '#0B0B0B',
    ink: '#E8E2D8',
    inkSecondary: '#A0988B',
    inkMuted: '#736C62',
    hairline: '#262421',
    accent: '#DF8574',
    accentSubtle: 'rgba(223, 133, 116, 0.15)',
    selectionBg: 'rgba(223, 133, 116, 0.23)',
    goldLeaf: '#C49F56',
    highlights: darkHighlights(false),
  },
  HIGH_CONTRAST_LIGHT: {
    theme: 'HIGH_CONTRAST_LIGHT',
    label: 'High-Contrast Paper',
    shortLabel: 'HC Paper',
    isDark: false,
    paper: '#FAF8F3',
    desk: '#E8E4DA',
    cover: '#1D1B18',
    surface: '#EEEAE0',
    surfaceSubtle: '#F3F0E8',
    ink: '#111111',
    inkSecondary: '#3D3A34',
    inkMuted: '#5A564E',
    hairline: '#B5AFA2',
    accent: '#8C2D19',
    accentSubtle: 'rgba(140, 45, 25, 0.13)',
    selectionBg: 'rgba(140, 45, 25, 0.22)',
    goldLeaf: '#9C7320',
    highlights: lightHighlights(true),
  },
  HIGH_CONTRAST_DARK: {
    theme: 'HIGH_CONTRAST_DARK',
    label: 'High-Contrast Night',
    shortLabel: 'HC Night',
    isDark: true,
    paper: '#0A0A0A',
    desk: '#000000',
    cover: '#1A1917',
    surface: '#191919',
    surfaceSubtle: '#121212',
    ink: '#F5F2EB',
    inkSecondary: '#C2BCB0',
    inkMuted: '#948E82',
    hairline: '#45423D',
    accent: '#F09482',
    accentSubtle: 'rgba(240, 148, 130, 0.17)',
    selectionBg: 'rgba(240, 148, 130, 0.25)',
    goldLeaf: '#DAB563',
    highlights: darkHighlights(true),
  },
};

export const THEME_LIST: BsbPalette[] = Object.values(PALETTES);

export interface FontMeta {
  choice: FontChoice;
  label: string;
  shortLabel: string;
  subtitle: string;
  cssFamily: string;
}

export const FONTS: Record<FontChoice, FontMeta> = {
  LITERATA: {
    choice: 'LITERATA',
    label: 'Literata',
    shortLabel: 'Literata',
    subtitle: 'Book serif with optical sizing',
    cssFamily: '"BSB Literata", Georgia, serif',
  },
  EB_GARAMOND: {
    choice: 'EB_GARAMOND',
    label: 'EB Garamond',
    shortLabel: 'Garamond',
    subtitle: 'Classical Renaissance serif',
    cssFamily: '"BSB EB Garamond", Georgia, serif',
  },
  SOURCE_SERIF_4: {
    choice: 'SOURCE_SERIF_4',
    label: 'Source Serif 4',
    shortLabel: 'Source Serif',
    subtitle: 'Transitional serif with optical sizing',
    cssFamily: '"BSB Source Serif 4", Georgia, serif',
  },
  SPECTRAL: {
    choice: 'SPECTRAL',
    label: 'Spectral',
    shortLabel: 'Spectral',
    subtitle: 'Refined French editorial serif',
    cssFamily: '"BSB Spectral", Georgia, serif',
  },
  ALEGREYA: {
    choice: 'ALEGREYA',
    label: 'Alegreya',
    shortLabel: 'Alegreya',
    subtitle: 'Calligraphic literary serif',
    cssFamily: '"BSB Alegreya", Georgia, serif',
  },
  ATKINSON_HYPERLEGIBLE: {
    choice: 'ATKINSON_HYPERLEGIBLE',
    label: 'Atkinson Hyperlegible',
    shortLabel: 'Atkinson',
    subtitle: 'High-legibility humanist sans',
    cssFamily: '"BSB Atkinson", system-ui, sans-serif',
  },
};

export const FONT_LIST: FontMeta[] = Object.values(FONTS);

export function applyPaletteToDocument(palette: BsbPalette, font: FontMeta): void {
  const root = document.documentElement;
  root.style.colorScheme = palette.isDark ? 'dark' : 'light';
  root.style.setProperty('--bsb-paper', palette.paper);
  root.style.setProperty('--bsb-desk', palette.desk);
  root.style.setProperty('--bsb-surface', palette.surface);
  root.style.setProperty('--bsb-surface-subtle', palette.surfaceSubtle);
  root.style.setProperty('--bsb-ink', palette.ink);
  root.style.setProperty('--bsb-ink-secondary', palette.inkSecondary);
  root.style.setProperty('--bsb-ink-muted', palette.inkMuted);
  root.style.setProperty('--bsb-hairline', palette.hairline);
  root.style.setProperty('--bsb-accent', palette.accent);
  root.style.setProperty('--bsb-accent-subtle', palette.accentSubtle);
  root.style.setProperty('--bsb-selection', palette.selectionBg);
  root.style.setProperty('--bsb-gold', palette.goldLeaf);
  root.style.setProperty('--bsb-font', font.cssFamily);

  const meta = document.querySelector('meta[name="theme-color"]');
  if (meta) meta.setAttribute('content', palette.paper);
}
