export type Locale = 'es' | 'en' | 'fr';

export const SUPPORTED_LOCALES: Locale[] = ['es', 'en', 'fr'];

export const LOCALE_META: Record<Locale, { label: string; short: string; intl: string }> = {
  es: { label: 'Español', short: 'ES', intl: 'es-ES' },
  en: { label: 'English', short: 'EN', intl: 'en-US' },
  fr: { label: 'Français', short: 'FR', intl: 'fr-FR' },
};
