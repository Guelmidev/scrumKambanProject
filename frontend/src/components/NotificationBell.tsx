import { useCallback, useEffect, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { Bell, Check, CheckCheck, KeyRound, Loader2 } from 'lucide-react';
import { notificationApi, teamApi } from '../api/endpoints';
import { useAuth } from '../context/AuthContext';
import { useWorkspace } from '../context/WorkspaceContext';
import { useToast } from './ToastProvider';
import { useI18n } from '../i18n/I18nContext';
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

function extractInvitationId(url: string | null): string | null {
  if (!url) return null;
  try {
    return new URL(url, window.location.origin).searchParams.get('invitationId');
  } catch {
    return null;
  }
}

export function NotificationBell() {
  const navigate = useNavigate();
  const { user } = useAuth();
  const { openModal, teams, selectTeam, selectProject, refreshTeams } = useWorkspace();
  const { showError, showSuccess } = useToast();
  const { t } = useI18n();

  const [open, setOpen] = useState(false);
  const [items, setItems] = useState<NotificationItem[]>([]);
  const [loading, setLoading] = useState(false);
  const [markingId, setMarkingId] = useState<string | null>(null);
  const [markingAll, setMarkingAll] = useState(false);
  const [acceptingId, setAcceptingId] = useState<string | null>(null);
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

  useEffect(() => {
    if (!user?.id) return;
    const handleNewNotification = (event: Event) => {
      const incoming = (event as CustomEvent<NotificationItem>).detail;
      if (!incoming || !incoming.id) return;
      setItems((prev) => (prev.some((n) => n.id === incoming.id) ? prev : [incoming, ...prev]));
    };
    window.addEventListener('ao:notification-new', handleNewNotification);
    return () => window.removeEventListener('ao:notification-new', handleNewNotification);
  }, [user?.id]);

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
    if (unreadCount === 0 || markingAll) return;
    setMarkingAll(true);
    try {
      await notificationApi.markAllAsRead();
      setItems((prev) => prev.map((it) => (it.isRead ? it : { ...it, isRead: true })));
    } catch (err) {
      showError(err, 'No se pudieron marcar todas como leídas.');
    } finally {
      setMarkingAll(false);
    }
  };

  const handleAcceptInvitation = async (notif: NotificationItem) => {
    const invitationId = extractInvitationId(notif.targetUrl);
    if (!invitationId) {
      setOpen(false);
      openModal('join');
      return;
    }
    setAcceptingId(notif.id);
    try {
      await teamApi.acceptInvitation({ invitationId });
      if (!notif.isRead) {
        const updated = await notificationApi.markAsRead(notif.id);
        setItems((prev) => prev.map((it) => (it.id === updated.id ? updated : it)));
      }
      await refreshTeams();
      showSuccess('Te has unido al equipo correctamente.');
      setOpen(false);
      navigate('/team');
    } catch (err) {
      showError(err, 'No se pudo aceptar la invitación.');
    } finally {
      setAcceptingId(null);
    }
  };

  const handleClickItem = async (notif: NotificationItem) => {
    if (!notif.isRead) {
      await handleMarkRead(notif);
    }
    let target = normalizeTargetUrl(notif.targetUrl);
    if (target) {
      if (notif.projectId && /^\/board(\?|$)/.test(target)) {
        target = `/projects/${notif.projectId}${target}`;
      }
      const projectMatch = target.match(/\/projects\/([0-9a-f-]{36})/i);
      const targetProjectId = projectMatch?.[1] ?? notif.projectId;
      if (targetProjectId) {
        const ownerTeam = teams.find((t) => t.projects.some((p) => p.id === targetProjectId));
        if (ownerTeam) {
          selectTeam(ownerTeam.id);
        }
        selectProject(targetProjectId);
      }
      setOpen(false);
      navigate(target);
    }
  };

  return (
    <div ref={containerRef} className="relative">
      <button
        type="button"
        onClick={() => setOpen((prev) => !prev)}
        aria-label={t('shell.notificationsAria')}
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
                disabled={markingAll}
                onClick={() => void handleMarkAllRead()}
                className="inline-flex items-center gap-1 text-[11px] font-medium text-accent hover:underline disabled:opacity-50 cursor-pointer"
              >
                {markingAll ? (
                  <Loader2 className="h-3.5 w-3.5 animate-spin" />
                ) : (
                  <CheckCheck className="h-3.5 w-3.5" />
                )}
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
                        disabled={acceptingId === notif.id}
                        onClick={() => void handleAcceptInvitation(notif)}
                        className="inline-flex items-center gap-1 rounded-md border border-accent/40 bg-accent/10 px-2 py-1 text-[11px] font-medium text-accent hover:bg-accent/15 disabled:opacity-50 cursor-pointer"
                      >
                        {acceptingId === notif.id ? (
                          <Loader2 className="h-3 w-3 animate-spin" />
                        ) : (
                          <KeyRound className="h-3 w-3" />
                        )}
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
