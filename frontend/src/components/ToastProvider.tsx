import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
  type ReactNode,
} from 'react';
import { AlertCircle, CheckCircle2, RotateCcw, X } from 'lucide-react';
import { ApiError } from '../api/client';

type ToastKind = 'success' | 'error' | 'undo';

interface ToastItem {
  id: number;
  kind: ToastKind;
  message: string;
  actionHint?: string;
  durationMs: number;
  createdAt: number;
  onUndo?: () => Promise<void> | void;
}

interface ToastContextValue {
  showSuccess: (message: string, durationMs?: number) => void;
  showError: (error: unknown, fallbackMessage?: string) => void;
  showUndo: (message: string, onUndo: () => Promise<void> | void, durationMs?: number) => void;
}

const ToastContext = createContext<ToastContextValue | null>(null);

function UndoToastCard({
  toast,
  onDismiss,
}: {
  toast: ToastItem;
  onDismiss: (id: number) => void;
}) {
  const [remainingMs, setRemainingMs] = useState(toast.durationMs);
  const [undoing, setUndoing] = useState(false);

  useEffect(() => {
    const interval = window.setInterval(() => {
      const elapsed = Date.now() - toast.createdAt;
      const next = Math.max(0, toast.durationMs - elapsed);
      setRemainingMs(next);
    }, 100);
    return () => window.clearInterval(interval);
  }, [toast.createdAt, toast.durationMs]);

  const progress = Math.max(0, Math.min(100, (remainingMs / toast.durationMs) * 100));
  const secondsLeft = Math.ceil(remainingMs / 1000);

  const handleUndo = async () => {
    if (!toast.onUndo || undoing) return;
    setUndoing(true);
    try {
      await toast.onUndo();
    } finally {
      onDismiss(toast.id);
    }
  };

  return (
    <div
      role={toast.kind === 'error' ? 'alert' : 'status'}
      className={`ao-popover pointer-events-auto relative overflow-hidden rounded-lg border bg-surface-elevated px-4 py-3 text-sm ring-1 ring-black/5 dark:ring-white/5 transition-all duration-200 ${
        toast.kind === 'error'
          ? 'border-red-300 dark:border-red-900/70'
          : 'border-border-subtle'
      }`}
    >
      <div className="flex items-start gap-3">
        {toast.kind === 'error' ? (
          <AlertCircle className="mt-0.5 h-4 w-4 shrink-0 text-red-600 dark:text-red-400" />
        ) : (
          <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0 text-accent" />
        )}

        <div className="min-w-0 flex-1">
          <p className="font-medium text-text-primary">{toast.message}</p>
          {toast.actionHint && (
            <p className="mt-1 text-xs leading-relaxed text-text-secondary">
              {toast.actionHint}
            </p>
          )}
          {toast.kind === 'undo' && toast.onUndo && (
            <div className="mt-2 flex items-center gap-2">
              <button
                type="button"
                onClick={handleUndo}
                disabled={undoing}
                className="inline-flex items-center gap-1.5 rounded-md bg-accent px-2.5 py-1 text-xs font-medium text-white transition-colors hover:bg-accent-hover disabled:opacity-60 cursor-pointer"
              >
                <RotateCcw className="h-3.5 w-3.5" />
                {undoing ? 'Deshaciendo…' : 'Deshacer'}
              </button>
              <span className="text-xs text-text-secondary tabular-nums">{secondsLeft}s</span>
            </div>
          )}
        </div>

        <button
          type="button"
          onClick={() => onDismiss(toast.id)}
          aria-label="Cerrar notificación"
          className="inline-flex h-6 w-6 shrink-0 items-center justify-center rounded-md text-text-secondary transition-colors hover:bg-app hover:text-text-primary cursor-pointer"
        >
          <X className="h-3.5 w-3.5" />
        </button>
      </div>

      {toast.kind === 'undo' && (
        <div className="absolute bottom-0 left-0 right-0 h-0.5 bg-border-subtle">
          <div
            className="h-full bg-accent transition-[width] duration-100 ease-linear"
            style={{ width: `${progress}%` }}
          />
        </div>
      )}
    </div>
  );
}

export function ToastProvider({ children }: { children: ReactNode }) {
  const [toasts, setToasts] = useState<ToastItem[]>([]);
  const nextIdRef = useRef(1);
  const timersRef = useRef<Map<number, number>>(new Map());

  const dismiss = useCallback((id: number) => {
    const timer = timersRef.current.get(id);
    if (timer !== undefined) {
      window.clearTimeout(timer);
      timersRef.current.delete(id);
    }
    setToasts((prev) => prev.filter((t) => t.id !== id));
  }, []);

  const pushToast = useCallback(
    (item: Omit<ToastItem, 'id' | 'createdAt'>) => {
      const id = nextIdRef.current++;
      const createdAt = Date.now();
      setToasts((prev) => [...prev.slice(-3), { ...item, id, createdAt }]);
      const timer = window.setTimeout(() => {
        dismiss(id);
      }, item.durationMs);
      timersRef.current.set(id, timer);
    },
    [dismiss]
  );

  useEffect(() => {
    const timers = timersRef.current;
    return () => {
      timers.forEach((timer) => window.clearTimeout(timer));
      timers.clear();
    };
  }, []);

  const showSuccess = useCallback(
    (message: string, durationMs = 3500) => {
      pushToast({ kind: 'success', message, durationMs });
    },
    [pushToast]
  );

  const showError = useCallback(
    (error: unknown, fallbackMessage = 'No se pudo completar la acción.') => {
      if (error instanceof ApiError) {
        pushToast({
          kind: 'error',
          message: error.message,
          actionHint: error.actionHint,
          durationMs: 7000,
        });
        return;
      }
      if (error instanceof Error && error.message) {
        pushToast({
          kind: 'error',
          message: error.message,
          durationMs: 6000,
        });
        return;
      }
      pushToast({
        kind: 'error',
        message: fallbackMessage,
        durationMs: 6000,
      });
    },
    [pushToast]
  );

  const showUndo = useCallback(
    (message: string, onUndo: () => Promise<void> | void, durationMs = 5000) => {
      pushToast({
        kind: 'undo',
        message,
        onUndo,
        durationMs,
      });
    },
    [pushToast]
  );

  const value = useMemo<ToastContextValue>(
    () => ({ showSuccess, showError, showUndo }),
    [showSuccess, showError, showUndo]
  );

  return (
    <ToastContext.Provider value={value}>
      {children}
      <div
        aria-live="polite"
        className="pointer-events-none fixed bottom-4 right-4 z-50 flex w-full max-w-sm flex-col gap-2.5 px-4 sm:px-0"
      >
        {toasts.map((toast) => (
          <UndoToastCard key={toast.id} toast={toast} onDismiss={dismiss} />
        ))}
      </div>
    </ToastContext.Provider>
  );
}

export function useToast(): ToastContextValue {
  const ctx = useContext(ToastContext);
  if (!ctx) {
    throw new Error('useToast debe usarse dentro de ToastProvider.');
  }
  return ctx;
}
