import { Globe } from 'lucide-react';
import { useI18n } from '../i18n/I18nContext';
import { LOCALE_META, SUPPORTED_LOCALES } from '../i18n/types';

export function LanguageSelector() {
  const { locale, setLocale, t } = useI18n();

  return (
    <div
      role="group"
      aria-label={t('language.label')}
      className="inline-flex items-center gap-0.5 rounded-md border border-border-subtle bg-app p-0.5 text-[11px]"
    >
      <Globe className="mx-1 h-3.5 w-3.5 text-text-secondary hidden sm:inline" />
      {SUPPORTED_LOCALES.map((loc) => {
        const active = locale === loc;
        return (
          <button
            key={loc}
            type="button"
            onClick={() => setLocale(loc)}
            title={LOCALE_META[loc].label}
            aria-pressed={active}
            className={`rounded px-1.5 py-1 font-medium transition-colors cursor-pointer ${
              active
                ? 'bg-surface text-accent shadow-xs'
                : 'text-text-secondary hover:text-text-primary'
            }`}
          >
            {LOCALE_META[loc].short}
          </button>
        );
      })}
    </div>
  );
}
