import { useCallback, useEffect, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { Bell, Check, CheckCheck, KeyRound, Loader2 } from 'lucide-react';
import { notificationApi } from '../api/endpoints';
import { useAuth } from '../context/AuthContext';
import { useWorkspace } from '../context/WorkspaceContext';
import { useRealtime } from '../hooks/useRealtime';
import { useToast } from './ToastProvider';
import { formatLocalDateTime } from '../utils/methodology';
import type { NotificationItem, NotificationType } from '../types/api';

const NOTIF_TYPE_LABELS: Record<NotificationType, string> = {
  ASSIGNED: 'Asignación',
  REVIEW_REQUESTED: 'Revisión',
  CHANGES_REQUESTED: 'Cambios',
  INVITATION: 'Invitación',
  MENTIONED: 'Mención',
  DIRECT_MESSAGE: 'Privado',
  DEPENDENCY_UNBLOCKED: 'Desbloqueo',
};

function normalizeTargetUrl(url: string | null): string | null {
  if (!url) return null;
  if (url === '/teams') return '/team';
  return url;
}

export function NotificationBell() {
  const navigate = useNavigate();
  const { user } = useAuth();
  const { openModal } = useWorkspace();
  const { showError } = useToast();

  const [open, setOpen] = useState(false);
  const [items, setItems] = useState<NotificationItem[]>([]);
  const [loading, setLoading] = useState(false);
  const [markingId, setMarkingId] = useState<string | null>(null);
  const containerRef = useRef<HTMLDivElement>(null);

  const loadNotifications = useCallback(async (silent = false) => {
    if (!silent) setLoading(true);
    try {
      const data = await notificationApi.list();
      setItems(data);
    } catch {
      // silent polling failure
    } finally {
      if (!silent) setLoading(false);
    }
  }, []);

  useEffect(() => {
    void loadNotifications(true);
    const timer = window.setInterval(() => {
      void loadNotifications(true);
    }, 60000);
    return () => window.clearInterval(timer);
  }, [loadNotifications]);

  useRealtime({
    enabled: Boolean(user?.id),
    handlers: {
      onNotification: (raw) => {
        const incoming = raw as NotificationItem;
        if (!incoming || !incoming.id) return;
        setItems((prev) => (prev.some((n) => n.id === incoming.id) ? prev : [incoming, ...prev]));
      },
    },
  });

  useEffect(() => {
    if (open) {
      void loadNotifications(false);
    }
  }, [open, loadNotifications]);

  useEffect(() => {
    const handleOutside = (e: MouseEvent) => {
      if (containerRef.current && !containerRef.current.contains(e.target as Node)) {
        setOpen(false);
      }
    };
    document.addEventListener('mousedown', handleOutside);
    return () => document.removeEventListener('mousedown', handleOutside);
  }, []);

  const unreadCount = items.filter((n) => !n.isRead).length;

  const handleMarkRead = async (notif: NotificationItem) => {
    if (notif.isRead) return;
    setMarkingId(notif.id);
    try {
      const updated = await notificationApi.markAsRead(notif.id);
      setItems((prev) => prev.map((it) => (it.id === updated.id ? updated : it)));
    } catch (err) {
      showError(err, 'No se pudo marcar como leída.');
    } finally {
      setMarkingId(null);
    }
  };

  const handleMarkAllRead = async () => {
    const unread = items.filter((n) => !n.isRead);
    if (unread.length === 0) return;
    try {
      const results = await Promise.all(unread.map((n) => notificationApi.markAsRead(n.id)));
      const byId = new Map(results.map((r) => [r.id, r]));
      setItems((prev) => prev.map((it) => byId.get(it.id) ?? it));
    } catch (err) {
      showError(err, 'No se pudieron marcar todas como leídas.');
    }
  };

  const handleClickItem = async (notif: NotificationItem) => {
    if (!notif.isRead) {
      await handleMarkRead(notif);
    }
    const target = normalizeTargetUrl(notif.targetUrl);
    if (target) {
      setOpen(false);
      navigate(target);
    }
  };

  return (
    <div ref={containerRef} className="relative">
      <button
        type="button"
        onClick={() => setOpen((prev) => !prev)}
        aria-label="Notificaciones"
        title="Notificaciones"
        className="relative inline-flex h-9 w-9 items-center justify-center rounded-md border border-border-subtle bg-surface text-text-secondary transition-colors hover:text-text-primary cursor-pointer"
      >
        <Bell className="h-4 w-4" />
        {unreadCount > 0 && (
          <span className="absolute -right-1 -top-1 inline-flex h-4 min-w-[16px] items-center justify-center rounded-full bg-accent px-1 text-[10px] font-semibold leading-none text-white tabular-nums">
            {unreadCount > 99 ? '99+' : unreadCount}
          </span>
        )}
      </button>

      {open && (
        <div className="ao-popover absolute right-0 mt-1.5 w-80 overflow-hidden rounded-lg border border-border-subtle bg-surface-elevated ring-1 ring-black/5 dark:ring-white/5 sm:w-96">
          <div className="flex items-center justify-between border-b border-border-subtle bg-app/60 px-4 py-2.5">
            <span className="text-xs font-semibold text-text-primary">
              Notificaciones {unreadCount > 0 ? `(${unreadCount})` : ''}
            </span>
            {unreadCount > 0 && (
              <button
                type="button"
                onClick={() => void handleMarkAllRead()}
                className="inline-flex items-center gap-1 text-[11px] font-medium text-accent hover:underline cursor-pointer"
              >
                <CheckCheck className="h-3.5 w-3.5" />
                Marcar todo leído
              </button>
            )}
          </div>

          <div className="max-h-96 overflow-y-auto divide-y divide-border-subtle">
            {loading && items.length === 0 ? (
              <div className="flex items-center justify-center p-6 text-xs text-text-secondary">
                <Loader2 className="mr-2 h-3.5 w-3.5 animate-spin text-accent" />
                Cargando notificaciones…
              </div>
            ) : items.length === 0 ? (
              <div className="flex flex-col items-center gap-2 p-6 text-center text-xs text-text-secondary">
                <Bell className="h-6 w-6 text-text-secondary/40" />
                <p>No tienes notificaciones por ahora.</p>
              </div>
            ) : (
              items.map((notif) => (
                <div
                  key={notif.id}
                  className={`px-4 py-3 text-xs transition-colors ${
                    notif.isRead ? 'bg-surface' : 'bg-accent/5'
                  }`}
                >
                  <div className="flex items-start justify-between gap-2">
                    <button
                      type="button"
                      onClick={() => void handleClickItem(notif)}
                      className="min-w-0 flex-1 text-left cursor-pointer"
                    >
                      <div className="flex items-center gap-1.5">
                        {!notif.isRead && (
                          <span className="h-1.5 w-1.5 shrink-0 rounded-full bg-accent" />
                        )}
                        <span className="rounded border border-border-subtle bg-app px-1.5 py-0.5 text-[10px] font-medium text-text-secondary">
                          {NOTIF_TYPE_LABELS[notif.type]}
                        </span>
                        <span className="text-[10px] text-text-secondary">
                          {formatLocalDateTime(notif.createdAt)}
                        </span>
                      </div>
                      <p
                        className={`mt-1.5 leading-relaxed ${
                          notif.isRead ? 'text-text-secondary' : 'font-medium text-text-primary'
                        }`}
                      >
                        {notif.message}
                      </p>
                    </button>

                    {!notif.isRead && (
                      <button
                        type="button"
                        disabled={markingId === notif.id}
                        onClick={() => void handleMarkRead(notif)}
                        title="Marcar como leída"
                        aria-label="Marcar como leída"
                        className="shrink-0 rounded p-1 text-text-secondary hover:bg-app hover:text-accent disabled:opacity-50 cursor-pointer"
                      >
                        {markingId === notif.id ? (
                          <Loader2 className="h-3.5 w-3.5 animate-spin" />
                        ) : (
                          <Check className="h-3.5 w-3.5" />
                        )}
                      </button>
                    )}
                  </div>

                  {notif.type === 'INVITATION' && (
                    <div className="mt-2 flex items-center gap-2">
                      <button
                        type="button"
                        onClick={() => {
                          setOpen(false);
                          openModal('join');
                        }}
                        className="inline-flex items-center gap-1 rounded-md border border-accent/40 bg-accent/10 px-2 py-1 text-[11px] font-medium text-accent hover:bg-accent/15 cursor-pointer"
                      >
                        <KeyRound className="h-3 w-3" />
                        Aceptar invitación
                      </button>
                    </div>
                  )}
                </div>
              ))
            )}
          </div>
        </div>
      )}
    </div>
  );
}
