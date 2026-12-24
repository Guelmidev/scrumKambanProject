import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from 'react';
import { translations, type TranslationKey } from './translations';
import { LOCALE_META, SUPPORTED_LOCALES, type Locale } from './types';

const LOCALE_STORAGE_KEY = 'ao_locale';

function detectInitialLocale(): Locale {
  if (typeof window === 'undefined') return 'es';
  try {
    const stored = window.localStorage.getItem(LOCALE_STORAGE_KEY);
    if (stored && SUPPORTED_LOCALES.includes(stored as Locale)) {
      return stored as Locale;
    }
  } catch {
    // ignore storage errors
  }
  const nav = (window.navigator?.language || 'es').toLowerCase();
  if (nav.startsWith('en')) return 'en';
  if (nav.startsWith('fr')) return 'fr';
  return 'es';
}

let activeLocale: Locale = detectInitialLocale();

export function getActiveLocale(): Locale {
  return activeLocale;
}

export function getIntlLocale(): string {
  return LOCALE_META[activeLocale].intl;
}

export function translate(
  key: TranslationKey,
  vars?: Record<string, string | number>,
  locale: Locale = activeLocale
): string {
  const dict = translations[locale] ?? translations.es;
  let template = dict[key] ?? translations.es[key] ?? key;
  if (vars) {
    for (const [k, v] of Object.entries(vars)) {
      template = template.split(`{${k}}`).join(String(v));
    }
  }
  return template;
}

interface I18nContextValue {
  locale: Locale;
  intlLocale: string;
  setLocale: (next: Locale) => void;
  t: (key: TranslationKey, vars?: Record<string, string | number>) => string;
}

const I18nContext = createContext<I18nContextValue | null>(null);

export function I18nProvider({ children }: { children: ReactNode }) {
  const [locale, setLocaleState] = useState<Locale>(() => activeLocale);

  useEffect(() => {
    activeLocale = locale;
    document.documentElement.lang = locale;
  }, [locale]);

  const setLocale = useCallback((next: Locale) => {
    activeLocale = next;
    setLocaleState(next);
    document.documentElement.lang = next;
    try {
      window.localStorage.setItem(LOCALE_STORAGE_KEY, next);
    } catch {
      // ignore storage errors
    }
  }, []);

  const t = useCallback(
    (key: TranslationKey, vars?: Record<string, string | number>) =>
      translate(key, vars, locale),
    [locale]
  );

  const value = useMemo<I18nContextValue>(
    () => ({
      locale,
      intlLocale: LOCALE_META[locale].intl,
      setLocale,
      t,
    }),
    [locale, setLocale, t]
  );

  return <I18nContext.Provider value={value}>{children}</I18nContext.Provider>;
}

export function useI18n(): I18nContextValue {
  const ctx = useContext(I18nContext);
  if (!ctx) {
    throw new Error('useI18n must be used within I18nProvider.');
  }
  return ctx;
}
