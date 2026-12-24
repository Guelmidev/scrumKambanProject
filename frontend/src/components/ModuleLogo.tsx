export type ModuleLogoKey =
  | 'brand'
  | 'home'
  | 'my-work'
  | 'projects'
  | 'board'
  | 'backlog'
  | 'sprints'
  | 'calendar'
  | 'metrics'
  | 'chat'
  | 'team'
  | 'activity'
  | 'settings';

export type ModuleLogoVariant = 'tile' | 'glyph';
export type ModuleLogoSize = 'xs' | 'sm' | 'md' | 'lg' | 'xl';

interface ModuleLogoProps {
  name: ModuleLogoKey;
  variant?: ModuleLogoVariant;
  size?: ModuleLogoSize;
  className?: string;
  title?: string;
}

const TILE_SIZES: Record<ModuleLogoSize, string> = {
  xs: 'h-6 w-6 rounded-md',
  sm: 'h-8 w-8 rounded-lg',
  md: 'h-9 w-9 rounded-[10px]',
  lg: 'h-11 w-11 rounded-xl',
  xl: 'h-14 w-14 rounded-2xl',
};

const TILE_ICON_SIZES: Record<ModuleLogoSize, string> = {
  xs: 'h-3.5 w-3.5',
  sm: 'h-4.5 w-4.5',
  md: 'h-5 w-5',
  lg: 'h-6 w-6',
  xl: 'h-8 w-8',
};

const GLYPH_SIZES: Record<ModuleLogoSize, string> = {
  xs: 'h-4 w-4',
  sm: 'h-4.5 w-4.5',
  md: 'h-5 w-5',
  lg: 'h-6 w-6',
  xl: 'h-8 w-8',
};

// Light Mode = crisp white Odoo 18 tile; Dark Mode = Option B dark tinted glass tile
const DARK_TILE_STYLES: Record<ModuleLogoKey, string> = {
  brand: 'dark:bg-[#a9729a]/15 dark:border-[#c084b8]/30 dark:shadow-none',
  home: 'dark:bg-indigo-500/15 dark:border-indigo-400/25 dark:shadow-none',
  'my-work': 'dark:bg-orange-500/15 dark:border-orange-400/25 dark:shadow-none',
  projects: 'dark:bg-blue-500/15 dark:border-blue-400/25 dark:shadow-none',
  board: 'dark:bg-sky-500/15 dark:border-sky-400/25 dark:shadow-none',
  backlog: 'dark:bg-amber-500/15 dark:border-amber-400/25 dark:shadow-none',
  sprints: 'dark:bg-violet-500/15 dark:border-violet-400/25 dark:shadow-none',
  calendar: 'dark:bg-rose-500/15 dark:border-rose-400/25 dark:shadow-none',
  metrics: 'dark:bg-emerald-500/15 dark:border-emerald-400/25 dark:shadow-none',
  chat: 'dark:bg-cyan-500/15 dark:border-cyan-400/25 dark:shadow-none',
  team: 'dark:bg-teal-500/15 dark:border-teal-400/25 dark:shadow-none',
  activity: 'dark:bg-fuchsia-500/15 dark:border-fuchsia-400/25 dark:shadow-none',
  settings: 'dark:bg-slate-400/15 dark:border-slate-400/25 dark:shadow-none',
};

// Two-tone color pairs adapted cleanly across Light and Dark themes
const PALETTES: Record<ModuleLogoKey, { primary: string; accent: string; tertiary?: string }> = {
  brand: {
    primary: 'text-[#714B67] dark:text-[#C084B8]',
    accent: 'text-[#C084B8] dark:text-[#E9BFE2]',
  },
  home: {
    primary: 'text-[#4338CA] dark:text-[#818CF8]',
    accent: 'text-[#818CF8] dark:text-[#C7D2FE]',
  },
  'my-work': {
    primary: 'text-[#EA580C] dark:text-[#FB923C]',
    accent: 'text-[#FDBA74] dark:text-[#FED7AA]',
  },
  projects: {
    primary: 'text-[#1D4ED8] dark:text-[#60A5FA]',
    accent: 'text-[#60A5FA] dark:text-[#BFDBFE]',
  },
  board: {
    primary: 'text-[#0369A1] dark:text-[#38BDF8]',
    accent: 'text-[#38BDF8] dark:text-[#BAE6FD]',
  },
  backlog: {
    primary: 'text-[#B45309] dark:text-[#F59E0B]',
    accent: 'text-[#F59E0B] dark:text-[#FBBF24]',
    tertiary: 'text-[#FCD34D] dark:text-[#FDE68A]',
  },
  sprints: {
    primary: 'text-[#6D28D9] dark:text-[#A78BFA]',
    accent: 'text-[#C4B5FD] dark:text-[#DDD6FE]',
  },
  calendar: {
    primary: 'text-[#BE123C] dark:text-[#FB7185]',
    accent: 'text-[#FDA4AF] dark:text-[#FECDD3]',
  },
  metrics: {
    primary: 'text-[#047857] dark:text-[#34D399]',
    accent: 'text-[#34D399] dark:text-[#A7F3D0]',
  },
  chat: {
    primary: 'text-[#0E7490] dark:text-[#22D3EE]',
    accent: 'text-[#22D3EE] dark:text-[#A5F3FC]',
  },
  team: {
    primary: 'text-[#0F766E] dark:text-[#2DD4BF]',
    accent: 'text-[#5EEAD4] dark:text-[#99F6E4]',
  },
  activity: {
    primary: 'text-[#A21CAF] dark:text-[#E879F9]',
    accent: 'text-[#E879F9] dark:text-[#F5D0FE]',
  },
  settings: {
    primary: 'text-[#334155] dark:text-[#94A3B8]',
    accent: 'text-[#94A3B8] dark:text-[#CBD5E1]',
  },
};

function renderSymbol(name: ModuleLogoKey, sizeClass: string) {
  const p = PALETTES[name];

  switch (name) {
    case 'brand':
      // Stylized geometric uppercase "A" formed by overlapping angular ribbon bars
      return (
        <svg viewBox="0 0 24 24" fill="none" className={sizeClass} aria-hidden="true">
          <path
            d="M12.2 3.2L19.4 19.2C19.65 19.75 19.25 20.38 18.65 20.38H15.55C15.16 20.38 14.81 20.15 14.66 19.79L10.35 9.85L12.2 3.2Z"
            className={`fill-current ${p.primary}`}
          />
          <path
            d="M11.15 3.65L13.85 3.65C14.3 3.65 14.7 3.94 14.83 4.37L10.05 16.5H14.5L15.75 19.35H6.1L11.15 3.65Z"
            opacity="0.18"
            className={`fill-current ${p.accent}`}
          />
          <path
            d="M10.7 3.2C11.35 3.2 12.1 3.2 12.2 3.2L6.65 19.75C6.51 20.13 6.15 20.38 5.75 20.38H4.6C3.98 20.38 3.57 19.73 3.84 19.17L10.7 3.2Z"
            className={`fill-current ${p.accent}`}
          />
          <path
            d="M7.85 13.6L16.3 15.85C16.78 15.98 17.07 16.47 16.94 16.95L16.7 17.8C16.57 18.28 16.08 18.57 15.6 18.44L6.9 16.12L7.85 13.6Z"
            className={`fill-current ${p.accent}`}
          />
          <path
            d="M14.15 15.27L16.3 15.85C16.78 15.98 17.07 16.47 16.94 16.95L16.7 17.8L15.1 17.37L14.15 15.27Z"
            className={`fill-current ${p.primary}`}
            opacity="0.35"
          />
        </svg>
      );

    case 'home':
      return (
        <svg viewBox="0 0 24 24" fill="none" className={sizeClass} aria-hidden="true">
          <rect
            x="5"
            y="10.2"
            width="14"
            height="10.3"
            rx="2.2"
            className={`fill-current ${p.accent}`}
          />
          <path
            d="M12.65 3.35C12.27 3.04 11.73 3.04 11.35 3.35L3.35 10.05C2.85 10.47 3.15 11.28 3.8 11.28H20.2C20.85 11.28 21.15 10.47 20.65 10.05L12.65 3.35Z"
            className={`fill-current ${p.primary}`}
          />
          <rect x="8.3" y="13" width="3" height="2.8" rx="0.7" className={`fill-current ${p.primary}`} />
          <rect x="12.7" y="13" width="3" height="2.8" rx="0.7" className={`fill-current ${p.primary}`} />
          <rect x="8.3" y="16.8" width="3" height="2.6" rx="0.7" className={`fill-current ${p.primary}`} />
          <rect x="12.7" y="16.8" width="3" height="2.6" rx="0.7" className={`fill-current ${p.primary}`} />
        </svg>
      );

    case 'my-work':
      return (
        <svg viewBox="0 0 24 24" fill="none" className={sizeClass} aria-hidden="true">
          <path
            d="M5.4 10.8H8.6L9.75 13.3C9.95 13.73 10.38 14 10.85 14H13.15C13.62 14 14.05 13.73 14.25 13.3L15.4 10.8H18.6C19.48 10.8 20.2 11.52 20.2 12.4V17.4C20.2 19.06 18.86 20.4 17.2 20.4H6.8C5.14 20.4 3.8 19.06 3.8 17.4V12.4C3.8 11.52 4.52 10.8 5.4 10.8Z"
            className={`fill-current ${p.primary}`}
          />
          <path
            d="M8.6 8.3L11.05 10.75L16.3 5.5"
            stroke="currentColor"
            strokeWidth="2.6"
            strokeLinecap="round"
            strokeLinejoin="round"
            className={p.accent}
          />
        </svg>
      );

    case 'projects':
      return (
        <svg viewBox="0 0 24 24" fill="none" className={sizeClass} aria-hidden="true">
          <path
            d="M4 7.5C4 6.12 5.12 5 6.5 5H9.6C10.17 5 10.72 5.24 11.1 5.66L12.35 7H17.5C18.88 7 20 8.12 20 9.5V16.8C20 18.18 18.88 19.3 17.5 19.3H6.5C5.12 19.3 4 18.18 4 16.8V7.5Z"
            className={`fill-current ${p.primary}`}
          />
          <rect x="6.5" y="8.4" width="11" height="4.8" rx="1.2" className={`fill-current ${p.accent}`} />
          <path
            d="M3.2 12.1C3.2 11.11 4.01 10.3 5 10.3H19C19.99 10.3 20.8 11.11 20.8 12.1L19.95 17.4C19.77 18.5 18.82 19.3 17.7 19.3H6.3C5.18 19.3 4.23 18.5 4.05 17.4L3.2 12.1Z"
            className={`fill-current ${p.primary}`}
          />
        </svg>
      );

    case 'board':
      return (
        <svg viewBox="0 0 24 24" fill="none" className={sizeClass} aria-hidden="true">
          <rect x="3.4" y="4.2" width="4.8" height="15.8" rx="1.4" className={`fill-current ${p.accent}`} />
          <rect x="9.6" y="4.2" width="4.8" height="12.2" rx="1.4" className={`fill-current ${p.accent}`} />
          <rect x="15.8" y="4.2" width="4.8" height="8.6" rx="1.4" className={`fill-current ${p.accent}`} />
          <rect x="3.4" y="4.2" width="4.8" height="4.1" rx="1.2" className={`fill-current ${p.primary}`} />
          <rect x="9.6" y="4.2" width="4.8" height="4.1" rx="1.2" className={`fill-current ${p.primary}`} />
          <rect x="15.8" y="4.2" width="4.8" height="4.1" rx="1.2" className={`fill-current ${p.primary}`} />
        </svg>
      );

    case 'backlog':
      return (
        <svg viewBox="0 0 24 24" fill="none" className={sizeClass} aria-hidden="true">
          <rect x="3.2" y="4.6" width="17.6" height="4" rx="1.6" className={`fill-current ${p.tertiary ?? p.accent}`} />
          <rect x="3.2" y="10" width="14.2" height="4" rx="1.6" className={`fill-current ${p.accent}`} />
          <rect x="3.2" y="15.4" width="10.8" height="4" rx="1.6" className={`fill-current ${p.primary}`} />
        </svg>
      );

    case 'sprints':
      return (
        <svg viewBox="0 0 24 24" fill="none" className={sizeClass} aria-hidden="true">
          <path
            d="M12.1 5.2C8.4 5.2 5.4 8.2 5.4 11.9C5.4 14.95 7.45 17.52 10.25 18.33"
            stroke="currentColor"
            strokeWidth="2.35"
            strokeLinecap="round"
            className={p.accent}
          />
          <path
            d="M12.1 5.2C15.8 5.2 18.6 8.2 18.6 11.9C18.6 15.6 15.6 18.6 11.9 18.6H4.2"
            stroke="currentColor"
            strokeWidth="2.35"
            strokeLinecap="round"
            className={p.primary}
          />
          <path
            d="M13.5 2.9L10.9 5.2L13.5 7.5"
            stroke="currentColor"
            strokeWidth="2.2"
            strokeLinecap="round"
            strokeLinejoin="round"
            className={p.primary}
          />
          <path
            d="M15.8 18.6H20.1"
            stroke="currentColor"
            strokeWidth="2.2"
            strokeLinecap="round"
            className={p.accent}
          />
          <path
            d="M18.3 16.5L20.6 18.6L18.3 20.7"
            stroke="currentColor"
            strokeWidth="2.1"
            strokeLinecap="round"
            strokeLinejoin="round"
            className={p.accent}
          />
        </svg>
      );

    case 'calendar':
      return (
        <svg viewBox="0 0 24 24" fill="none" className={sizeClass} aria-hidden="true">
          <rect x="3.5" y="6.2" width="17" height="14.3" rx="2.6" className={`fill-current ${p.accent}`} />
          <path
            d="M3.5 8.8C3.5 7.36 4.66 6.2 6.1 6.2H17.9C19.34 6.2 20.5 7.36 20.5 8.8V10.7H3.5V8.8Z"
            className={`fill-current ${p.primary}`}
          />
          <rect x="7.3" y="3.5" width="2.2" height="4.4" rx="1.1" className={`fill-current ${p.primary}`} />
          <rect x="14.5" y="3.5" width="2.2" height="4.4" rx="1.1" className={`fill-current ${p.primary}`} />
          <rect x="6.6" y="13" width="2.5" height="2.3" rx="0.6" className="fill-white/80 dark:fill-black/25" />
          <rect x="10.75" y="13" width="2.5" height="2.3" rx="0.6" className="fill-white/80 dark:fill-black/25" />
          <rect x="14.9" y="13" width="2.5" height="2.3" rx="0.6" className={`fill-current ${p.primary}`} />
          <rect x="6.6" y="16.5" width="2.5" height="2.3" rx="0.6" className="fill-white/80 dark:fill-black/25" />
          <rect x="10.75" y="16.5" width="2.5" height="2.3" rx="0.6" className="fill-white/80 dark:fill-black/25" />
        </svg>
      );

    case 'metrics':
      return (
        <svg viewBox="0 0 24 24" fill="none" className={sizeClass} aria-hidden="true">
          <rect x="3.5" y="14" width="4" height="6.2" rx="1.1" className={`fill-current ${p.primary}`} />
          <rect x="9.9" y="11" width="4" height="9.2" rx="1.1" className={`fill-current ${p.primary}`} />
          <rect x="16.3" y="8" width="4" height="12.2" rx="1.1" className={`fill-current ${p.accent}`} />
          <path
            d="M4.2 10.6L9.4 6.5L13.1 8.6L19.1 4"
            stroke="currentColor"
            strokeWidth="2.1"
            strokeLinecap="round"
            strokeLinejoin="round"
            className={p.primary}
          />
          <path
            d="M16.2 3.8H19.4V7"
            stroke="currentColor"
            strokeWidth="2.1"
            strokeLinecap="round"
            strokeLinejoin="round"
            className={p.primary}
          />
        </svg>
      );

    case 'chat':
      return (
        <svg viewBox="0 0 24 24" fill="none" className={sizeClass} aria-hidden="true">
          <path
            d="M16.6 10.1C19.1 10.1 21 11.78 21 13.85C21 14.9 20.5 15.84 19.7 16.52L20.3 19.1L17.6 17.65C17.28 17.7 16.95 17.73 16.6 17.73C14.1 17.73 12.1 16.05 12.1 13.92C12.1 11.78 14.1 10.1 16.6 10.1Z"
            className={`fill-current ${p.accent}`}
          />
          <path
            d="M9.6 4.8C13.3 4.8 16.2 7.22 16.2 10.22C16.2 13.22 13.3 15.65 9.6 15.65C8.55 15.65 7.56 15.46 6.68 15.11L3.4 16.9L4.3 13.56C3.48 12.66 3 11.49 3 10.22C3 7.22 5.9 4.8 9.6 4.8Z"
            className={`fill-current ${p.primary}`}
          />
          <circle cx="7.1" cy="10.25" r="1.05" className="fill-white/90 dark:fill-black/30" />
          <circle cx="9.65" cy="10.25" r="1.05" className="fill-white/90 dark:fill-black/30" />
          <circle cx="12.2" cy="10.25" r="1.05" className="fill-white/90 dark:fill-black/30" />
        </svg>
      );

    case 'team':
      return (
        <svg viewBox="0 0 24 24" fill="none" className={sizeClass} aria-hidden="true">
          <circle cx="6.1" cy="9.4" r="2.2" className={`fill-current ${p.accent}`} />
          <path d="M2.6 17.2C2.6 14.9 4.2 13.3 6.3 13.3C7.2 13.3 8 13.55 8.6 14C7.7 14.95 7.15 16.15 7.05 17.5H2.9C2.72 17.5 2.6 17.36 2.6 17.2Z" className={`fill-current ${p.accent}`} />
          <circle cx="17.9" cy="9.4" r="2.2" className={`fill-current ${p.accent}`} />
          <path d="M21.4 17.2C21.4 14.9 19.8 13.3 17.7 13.3C16.8 13.3 16 13.55 15.4 14C16.3 14.95 16.85 16.15 16.95 17.5H21.1C21.28 17.5 21.4 17.36 21.4 17.2Z" className={`fill-current ${p.accent}`} />
          <circle cx="12" cy="7.8" r="3" className={`fill-current ${p.primary}`} />
          <path d="M6.8 18.6C6.8 15.3 9.1 13.2 12 13.2C14.9 13.2 17.2 15.3 17.2 18.6C17.2 19.15 16.75 19.6 16.2 19.6H7.8C7.25 19.6 6.8 19.15 6.8 18.6Z" className={`fill-current ${p.primary}`} />
        </svg>
      );

    case 'activity':
      return (
        <svg viewBox="0 0 24 24" fill="none" className={sizeClass} aria-hidden="true">
          <path
            d="M12 2.8L4.8 5.9V11.3C4.8 16.05 7.87 20.12 12 21.35C16.13 20.12 19.2 16.05 19.2 11.3V5.9L12 2.8Z"
            className={`fill-current ${p.accent}`}
          />
          <path
            d="M12 2.8V21.35C7.87 20.12 4.8 16.05 4.8 11.3V5.9L12 2.8Z"
            opacity="0.28"
            className={`fill-current ${p.primary}`}
          />
          <path
            d="M7.6 12.2H9.6L10.95 9.1L12.85 15.1L14.2 12.2H16.4"
            stroke="currentColor"
            strokeWidth="2.1"
            strokeLinecap="round"
            strokeLinejoin="round"
            className={p.primary}
          />
        </svg>
      );

    case 'settings':
      return (
        <svg viewBox="0 0 24 24" fill="none" className={sizeClass} aria-hidden="true">
          <path
            fillRule="evenodd"
            clipRule="evenodd"
            d="M10.45 3.1C10.56 2.47 11.11 2 11.75 2H12.25C12.89 2 13.44 2.47 13.55 3.1L13.86 4.82C14.45 5.01 15.01 5.25 15.53 5.55L17 4.55C17.54 4.18 18.26 4.25 18.72 4.71L19.08 5.07C19.54 5.53 19.61 6.25 19.24 6.79L18.24 8.26C18.54 8.78 18.78 9.34 18.97 9.93L20.69 10.24C21.32 10.35 21.79 10.9 21.79 11.54V12.04C21.79 12.68 21.32 13.23 20.69 13.34L18.97 13.65C18.78 14.24 18.54 14.8 18.24 15.32L19.24 16.79C19.61 17.33 19.54 18.05 19.08 18.51L18.72 18.87C18.26 19.33 17.54 19.4 17 19.03L15.53 18.03C15.01 18.33 14.45 18.57 13.86 18.76L13.55 20.48C13.44 21.11 12.89 21.58 12.25 21.58H11.75C11.11 21.58 10.56 21.11 10.45 20.48L10.14 18.76C9.55 18.57 8.99 18.33 8.47 18.03L7 19.03C6.46 19.4 5.74 19.33 5.28 18.87L4.92 18.51C4.46 18.05 4.39 17.33 4.76 16.79L5.76 15.32C5.46 14.8 5.22 14.24 5.03 13.65L3.31 13.34C2.68 13.23 2.21 12.68 2.21 12.04V11.54C2.21 10.9 2.68 10.35 3.31 10.24L5.03 9.93C5.22 9.34 5.46 8.78 5.76 8.26L4.76 6.79C4.39 6.25 4.46 5.53 4.92 5.07L5.28 4.71C5.74 4.25 6.46 4.18 7 4.55L8.47 5.55C8.99 5.25 9.55 5.01 10.14 4.82L10.45 3.1ZM12 15.35C13.97 15.35 15.56 13.76 15.56 11.79C15.56 9.82 13.97 8.23 12 8.23C10.03 8.23 8.44 9.82 8.44 11.79C8.44 13.76 10.03 15.35 12 15.35Z"
            className={`fill-current ${p.primary}`}
          />
          <circle cx="12" cy="11.79" r="3.6" stroke="currentColor" strokeWidth="1.6" className={p.accent} />
        </svg>
      );
  }
}

export function ModuleLogo({
  name,
  variant = 'tile',
  size = 'md',
  className = '',
  title,
}: ModuleLogoProps) {
  if (variant === 'glyph') {
    return (
      <span
        title={title}
        className={`inline-flex shrink-0 items-center justify-center ${className}`}
      >
        {renderSymbol(name, GLYPH_SIZES[size])}
      </span>
    );
  }

  return (
    <span
      title={title}
      className={`inline-flex shrink-0 items-center justify-center border border-black/[0.08] bg-white shadow-[0_1px_2px_rgba(15,23,42,0.06)] transition-all duration-150 ${TILE_SIZES[size]} ${DARK_TILE_STYLES[name]} ${className}`}
    >
      {renderSymbol(name, TILE_ICON_SIZES[size])}
    </span>
  );
}
