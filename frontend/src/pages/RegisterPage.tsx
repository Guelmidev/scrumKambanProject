import { useState, type FormEvent } from 'react';
import { Link, Navigate, useNavigate } from 'react-router-dom';
import { AlertCircle, LayoutGrid, Loader2, Moon, Sun } from 'lucide-react';
import { ApiError } from '../api/client';
import { authApi } from '../api/endpoints';
import { useAuth } from '../context/AuthContext';
import { useTheme } from '../hooks/useTheme';
import { useI18n } from '../i18n/I18nContext';
import { LanguageSelector } from '../components/LanguageSelector';

export function RegisterPage() {
  const { user, register } = useAuth();
  const { isDark, toggleTheme } = useTheme();
  const { t } = useI18n();
  const navigate = useNavigate();

  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<{ message: string; actionHint?: string } | null>(null);

  if (user) {
    return <Navigate to="/" replace />;
  }

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setError(null);
    setSubmitting(true);
    try {
      await register({
        name: name.trim(),
        email: email.trim(),
        password,
      });
      navigate('/', { replace: true });
    } catch (err) {
      if (err instanceof ApiError) {
        setError({ message: err.message, actionHint: err.actionHint });
      } else {
        setError({ message: t('auth.registerFailed') });
      }
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="min-h-screen bg-app text-text-primary flex flex-col">
      <header className="h-14 border-b border-border-subtle bg-surface px-6 flex items-center justify-between">
        <div className="flex items-center gap-2.5">
          <div className="flex h-7 w-7 items-center justify-center rounded-md bg-accent text-white">
            <LayoutGrid className="h-4 w-4" />
          </div>
          <span className="text-sm font-semibold tracking-tight">Agile Organizer</span>
        </div>
        <div className="flex items-center gap-2">
          <LanguageSelector />
          <button
            type="button"
            onClick={() => toggleTheme(false)}
            aria-label={isDark ? t('theme.toLight') : t('theme.toDark')}
            className="inline-flex h-8 w-8 items-center justify-center rounded-md border border-border-subtle bg-surface text-text-secondary transition-colors hover:text-text-primary cursor-pointer"
          >
            {isDark ? <Sun className="h-4 w-4" /> : <Moon className="h-4 w-4" />}
          </button>
        </div>
      </header>

      <main className="flex-1 flex items-center justify-center p-6">
        <div className="w-full max-w-md rounded-lg border border-border-subtle bg-surface p-6">
          <h1 className="text-xl font-semibold tracking-tight">{t('auth.registerTitle')}</h1>
          <p className="mt-1 text-sm text-text-secondary">
            {t('auth.registerSubtitle')}
          </p>

          {error && (
            <div
              role="alert"
              className="mt-4 flex items-start gap-2.5 rounded-md border border-red-300 bg-red-50/70 p-3 text-sm text-red-900 dark:border-red-900/70 dark:bg-red-950/30 dark:text-red-200"
            >
              <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" />
              <div>
                <p className="font-medium">{error.message}</p>
                {error.actionHint && (
                  <p className="mt-0.5 text-xs opacity-90">{error.actionHint}</p>
                )}
              </div>
            </div>
          )}

          <form onSubmit={handleSubmit} className="mt-5 space-y-4">
            <div>
              <label htmlFor="register-name" className="block text-xs font-medium text-text-secondary">
                {t('auth.fullName')}
              </label>
              <input
                id="register-name"
                type="text"
                required
                autoComplete="name"
                value={name}
                onChange={(e) => setName(e.target.value)}
                placeholder={t('auth.fullNamePlaceholder')}
                className="mt-1.5 w-full rounded-md border border-border-subtle bg-app px-3 py-2 text-sm text-text-primary outline-none transition-colors focus:border-accent"
              />
            </div>

            <div>
              <label
                htmlFor="register-email"
                className="block text-xs font-medium text-text-secondary"
              >
                {t('auth.email')}
              </label>
              <input
                id="register-email"
                type="email"
                required
                autoComplete="email"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                placeholder={t('auth.emailPlaceholder')}
                className="mt-1.5 w-full rounded-md border border-border-subtle bg-app px-3 py-2 text-sm text-text-primary outline-none transition-colors focus:border-accent"
              />
            </div>

            <div>
              <label
                htmlFor="register-password"
                className="block text-xs font-medium text-text-secondary"
              >
                {t('auth.password')}
              </label>
              <input
                id="register-password"
                type="password"
                required
                minLength={6}
                autoComplete="new-password"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                placeholder={t('auth.passwordHint')}
                className="mt-1.5 w-full rounded-md border border-border-subtle bg-app px-3 py-2 text-sm text-text-primary outline-none transition-colors focus:border-accent"
              />
            </div>

            <button
              type="submit"
              disabled={submitting}
              className="w-full inline-flex items-center justify-center gap-2 rounded-md bg-accent px-4 py-2 text-sm font-medium text-white transition-colors hover:bg-accent-hover disabled:opacity-60 cursor-pointer"
            >
              {submitting && <Loader2 className="h-4 w-4 animate-spin" />}
              {t('auth.registerBtn')}
            </button>
          </form>

          <div className="my-5 flex items-center gap-3 text-xs text-text-secondary">
            <span className="h-px flex-1 bg-border-subtle" />
            <span>{t('auth.or')}</span>
            <span className="h-px flex-1 bg-border-subtle" />
          </div>

          <a
            href={authApi.googleOAuthUrl}
            className="w-full inline-flex items-center justify-center gap-2 rounded-md border border-border-subtle bg-surface px-4 py-2 text-sm font-medium text-text-primary transition-colors hover:bg-app"
          >
            <svg className="h-4 w-4" viewBox="0 0 24 24" aria-hidden="true">
              <path
                fill="currentColor"
                d="M21.8 12.23c0-.68-.06-1.36-.18-2.02H12v3.83h5.5a4.7 4.7 0 0 1-2.04 3.09v2.56h3.3c1.93-1.78 3.04-4.4 3.04-7.46Z"
              />
              <path
                fill="currentColor"
                d="M12 22c2.76 0 5.07-.91 6.76-2.47l-3.3-2.56c-.92.62-2.09.99-3.46.99-2.66 0-4.91-1.8-5.71-4.21H2.88v2.64A10 10 0 0 0 12 22Z"
              />
              <path
                fill="currentColor"
                d="M6.29 13.75a5.98 5.98 0 0 1 0-3.5V7.61H2.88a10 10 0 0 0 0 8.78l3.41-2.64Z"
              />
              <path
                fill="currentColor"
                d="M12 6.04c1.5 0 2.85.52 3.91 1.53l2.93-2.93C17.06 2.99 14.75 2 12 2a10 10 0 0 0-9.12 5.61l3.41 2.64c.8-2.41 3.05-4.21 5.71-4.21Z"
              />
            </svg>
            {t('auth.continueGoogle')}
          </a>

          <p className="mt-5 text-center text-sm text-text-secondary">
            {t('auth.hasAccount')}{' '}
            <Link to="/login" className="font-medium text-accent hover:underline">
              {t('auth.signIn')}
            </Link>
          </p>
        </div>
      </main>
    </div>
  );
}
