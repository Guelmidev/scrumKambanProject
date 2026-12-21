import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from 'react';
import { userApi } from '../api/endpoints';
import type { ThemePreference } from '../types/api';

const THEME_STORAGE_KEY = 'ao_theme';

interface ThemeContextValue {
  preference: ThemePreference;
  isDark: boolean;
  syncFromUser: (pref: ThemePreference) => void;
  toggleTheme: (syncToBackend: boolean) => void;
}

const ThemeContext = createContext<ThemeContextValue | null>(null);

function readStoredPreference(): ThemePreference {
  if (typeof window === 'undefined') return 'SYSTEM';
  try {
    const raw = window.localStorage.getItem(THEME_STORAGE_KEY);
    if (raw === 'LIGHT' || raw === 'DARK' || raw === 'SYSTEM') {
      return raw;
    }
  } catch {
    // ignore storage errors
  }
  return 'SYSTEM';
}

function writeStoredPreference(pref: ThemePreference): void {
  if (typeof window === 'undefined') return;
  try {
    window.localStorage.setItem(THEME_STORAGE_KEY, pref);
  } catch {
    // ignore storage errors
  }
}

function getSystemDark(): boolean {
  if (typeof window === 'undefined' || !window.matchMedia) return false;
  return window.matchMedia('(prefers-color-scheme: dark)').matches;
}

export function ThemeProvider({ children }: { children: ReactNode }) {
  const [preference, setPreference] = useState<ThemePreference>(() => readStoredPreference());
  const [systemDark, setSystemDark] = useState<boolean>(() => getSystemDark());

  useEffect(() => {
    if (typeof window === 'undefined' || !window.matchMedia) return;
    const media = window.matchMedia('(prefers-color-scheme: dark)');
    const handler = (event: MediaQueryListEvent) => {
      setSystemDark(event.matches);
    };
    media.addEventListener('change', handler);
    return () => media.removeEventListener('change', handler);
  }, []);

  const isDark = preference === 'DARK' || (preference === 'SYSTEM' && systemDark);

  useEffect(() => {
    document.documentElement.classList.toggle('dark', isDark);
  }, [isDark]);

  const syncFromUser = useCallback((pref: ThemePreference) => {
    if (pref === 'LIGHT' || pref === 'DARK') {
      setPreference(pref);
      writeStoredPreference(pref);
      return;
    }
    const stored = readStoredPreference();
    if (stored === 'SYSTEM') {
      setPreference('SYSTEM');
    }
  }, []);

  const toggleTheme = useCallback(
    (syncToBackend: boolean) => {
      const next: ThemePreference = isDark ? 'LIGHT' : 'DARK';
      setPreference(next);
      writeStoredPreference(next);
      if (syncToBackend) {
        void userApi.updateMe({ themePreference: next }).catch(() => {
          // Non-blocking sync: keep localStorage choice even if backend call fails
        });
      }
    },
    [isDark]
  );

  const value = useMemo<ThemeContextValue>(
    () => ({ preference, isDark, syncFromUser, toggleTheme }),
    [preference, isDark, syncFromUser, toggleTheme]
  );

  return <ThemeContext.Provider value={value}>{children}</ThemeContext.Provider>;
}

export function useTheme(): ThemeContextValue {
  const ctx = useContext(ThemeContext);
  if (!ctx) {
    throw new Error('useTheme debe usarse dentro de ThemeProvider.');
  }
  return ctx;
}
