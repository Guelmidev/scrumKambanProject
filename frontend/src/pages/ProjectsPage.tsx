import { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  AlertOctagon,
  FolderKanban,
  FolderPlus,
  KanbanSquare,
  Loader2,
  MessageCircle,
  Settings,
  Trash2,
} from 'lucide-react';
import { itemApi, projectApi } from '../api/endpoints';
import { useWorkspace } from '../context/WorkspaceContext';
import { useToast } from '../components/ToastProvider';
import { useI18n } from '../i18n/I18nContext';
import { Avatar } from '../components/Avatar';
import { canManageItems, METHODOLOGY_LABELS } from '../utils/methodology';
import type { BacklogItem, ProjectSummary } from '../types/api';

interface ProjectStats {
  total: number;
  active: number;
  done: number;
  blocked: number;
  participantIds: string[];
  error?: boolean;
}

export function ProjectsPage() {
  const { selectedTeam, selectedProjectId, selectProject, refreshTeams, openModal } = useWorkspace();
  const { showError, showSuccess } = useToast();
  const { t } = useI18n();
  const navigate = useNavigate();

  const [statsByProject, setStatsByProject] = useState<Record<string, ProjectStats>>({});
  const [loadingStats, setLoadingStats] = useState(false);
  const [deletingId, setDeletingId] = useState<string | null>(null);

  useEffect(() => {
    if (!selectedTeam || selectedTeam.projects.length === 0) {
      setStatsByProject({});
      return;
    }
    let active = true;
    setLoadingStats(true);
    Promise.all(
      selectedTeam.projects.map(async (proj) => {
        try {
          const items: BacklogItem[] = await itemApi.listItems(proj.id);
          const total = items.length;
          const done = items.filter((i) => i.status === 'DONE').length;
          const blocked = items.filter((i) => i.isBlocked && i.status !== 'DONE').length;
          const activeCount = items.filter(
            (i) => i.status === 'TODO' || i.status === 'IN_PROGRESS' || i.status === 'IN_REVIEW'
          ).length;
          const participantIds = Array.from(
            new Set(items.map((i) => i.assigneeId).filter((id): id is string => Boolean(id)))
          );
          return [proj.id, { total, active: activeCount, done, blocked, participantIds }] as const;
        } catch {
          return [
            proj.id,
            { total: 0, active: 0, done: 0, blocked: 0, participantIds: [] as string[], error: true },
          ] as const;
        }
      })
    )
      .then((entries) => {
        if (!active) return;
        const map: Record<string, ProjectStats> = {};
        for (const [id, st] of entries) map[id] = st;
        setStatsByProject(map);
      })
      .finally(() => {
        if (active) setLoadingStats(false);
      });
    return () => {
      active = false;
    };
  }, [selectedTeam]);

  if (!selectedTeam) {
    return (
      <div className="flex flex-1 items-center justify-center p-6">
        <div className="w-full max-w-md rounded-lg border border-border-subtle bg-surface p-6 text-center">
          <h1 className="text-base font-semibold">No perteneces a ningún equipo</h1>
          <p className="mt-2 text-sm text-text-secondary">
            Crea un equipo nuevo o únete con un código de invitación.
          </p>
          <div className="mt-5 flex justify-center gap-2">
            <button
              type="button"
              onClick={() => openModal('join')}
              className="rounded-md border border-border-subtle bg-surface px-3.5 py-2 text-xs font-medium text-text-primary hover:bg-app cursor-pointer"
            >
              Unirme con código
            </button>
            <button
              type="button"
              onClick={() => openModal('team')}
              className="rounded-md bg-accent px-3.5 py-2 text-xs font-medium text-white hover:bg-accent-hover cursor-pointer"
            >
              Crear equipo
            </button>
          </div>
        </div>
      </div>
    );
  }

  const isOwner = selectedTeam.myRole === 'OWNER';
  const canCreate = canManageItems(selectedTeam.myRole);
  const memberById = new Map(selectedTeam.members.map((m) => [m.userId, m]));

  const handleOpenBoard = (proj: ProjectSummary) => {
    selectProject(proj.id);
    navigate('/board');
  };

  const handleOpenChat = (proj: ProjectSummary) => {
    selectProject(proj.id);
    navigate(`/chat?project=${proj.id}`);
  };

  const handleOpenSettings = (proj: ProjectSummary) => {
    selectProject(proj.id);
    navigate('/settings');
  };

  const handleDelete = async (proj: ProjectSummary) => {
    if (!window.confirm(`¿Eliminar permanentemente el proyecto «${proj.name}» y todas sus tareas?`)) {
      return;
    }
    setDeletingId(proj.id);
    try {
      await projectApi.deleteProject(proj.id);
      await refreshTeams(selectedTeam.id);
      showSuccess(`Proyecto «${proj.name}» eliminado.`);
    } catch (err) {
      showError(err, 'No se pudo eliminar el proyecto.');
    } finally {
      setDeletingId(null);
    }
  };

  return (
    <div className="mx-auto w-full max-w-6xl px-5 py-6 space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <div className="flex items-center gap-2">
            <FolderKanban className="h-5 w-5 text-accent" />
            <h1 className="text-lg font-semibold tracking-tight">{t('projects.title')} · {selectedTeam.name}</h1>
          </div>
          <p className="mt-1 text-xs text-text-secondary">
            {selectedTeam.projects.length} proyecto{selectedTeam.projects.length === 1 ? '' : 's'} ·{' '}
            {selectedTeam.members.length} miembro{selectedTeam.members.length === 1 ? '' : 's'} con acceso.
          </p>
        </div>

        <div className="flex items-center gap-2">
          {loadingStats && <Loader2 className="h-4 w-4 animate-spin text-text-secondary" />}
          {canCreate && (
            <button
              type="button"
              onClick={() => openModal('project')}
              className="inline-flex items-center gap-1.5 rounded-md bg-accent px-3.5 py-2 text-xs font-medium text-white hover:bg-accent-hover cursor-pointer"
            >
              <FolderPlus className="h-4 w-4" />
              Nuevo proyecto
            </button>
          )}
        </div>
      </div>

      {selectedTeam.projects.length === 0 ? (
        <div className="rounded-lg border border-dashed border-border-subtle bg-surface p-12 text-center">
          <FolderKanban className="mx-auto h-8 w-8 text-text-secondary/40" />
          <p className="mt-3 text-sm font-medium text-text-primary">Aún no hay proyectos en este equipo</p>
          <p className="mt-1 text-xs text-text-secondary">
            Crea el primer proyecto eligiendo Scrum, Kanban o flujo Simple.
          </p>
          {canCreate && (
            <button
              type="button"
              onClick={() => openModal('project')}
              className="mt-4 inline-flex items-center gap-1.5 rounded-md bg-accent px-4 py-2 text-xs font-medium text-white hover:bg-accent-hover cursor-pointer"
            >
              <FolderPlus className="h-4 w-4" />
              Crear proyecto
            </button>
          )}
        </div>
      ) : (
        <div className="grid grid-cols-1 gap-5 md:grid-cols-2 lg:grid-cols-3">
          {selectedTeam.projects.map((proj) => {
            const st = statsByProject[proj.id] ?? { total: 0, active: 0, done: 0, blocked: 0, participantIds: [] };
            const pct = st.total > 0 ? Math.round((st.done / st.total) * 100) : 0;
            const isActiveProject = proj.id === selectedProjectId;
            const participants = st.participantIds
              .map((uid) => memberById.get(uid))
              .filter((m): m is NonNullable<typeof m> => Boolean(m));

            return (
              <article
                key={proj.id}
                className={`ao-card-hover flex flex-col overflow-hidden rounded-xl border bg-surface transition-all ${
                  isActiveProject ? 'border-accent/70 ring-1 ring-accent/20' : 'border-border-subtle'
                }`}
              >
                {proj.bannerUrl ? (
                  <img
                    src={proj.bannerUrl}
                    alt={`Banner de ${proj.name}`}
                    className="h-20 w-full object-cover border-b border-border-subtle"
                  />
                ) : (
                  <div className="h-2 w-full bg-accent/80" />
                )}

                <div className="flex flex-1 flex-col p-4 space-y-4">
                  <div className="flex items-start gap-3">
                    {proj.logoUrl ? (
                      <img
                        src={proj.logoUrl}
                        alt={proj.name}
                        className="h-10 w-10 shrink-0 rounded-lg border border-border-subtle object-cover"
                      />
                    ) : (
                      <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg border border-border-subtle bg-app font-mono text-xs font-semibold text-accent">
                        {proj.projectKey}
                      </div>
                    )}
                    <div className="min-w-0 flex-1">
                      <div className="flex items-center gap-2">
                        <h2 className="truncate text-sm font-semibold text-text-primary">{proj.name}</h2>
                        {isActiveProject && (
                          <span className="rounded bg-accent/10 px-1.5 py-0.5 text-[10px] font-medium text-accent">
                            Activo
                          </span>
                        )}
                      </div>
                      <p className="mt-0.5 text-[11px] text-text-secondary">
                        {proj.projectKey} · {METHODOLOGY_LABELS[proj.methodology]}
                      </p>
                    </div>
                  </div>

                  {/* Progreso de tareas */}
                  <div className="space-y-1.5">
                    {st.error ? (
                      <div className="flex items-center justify-between text-[11px] text-text-secondary">
                        <span>Resumen de tareas</span>
                        <span className="italic">No disponible</span>
                      </div>
                    ) : (
                      <>
                        <div className="flex items-center justify-between text-[11px] tabular-nums">
                          <span className="text-text-secondary">
                            {st.active} activa{st.active === 1 ? '' : 's'} · {st.done} hecha{st.done === 1 ? '' : 's'}
                          </span>
                          <span className="font-semibold text-text-primary">{pct}%</span>
                        </div>
                        <div className="h-1.5 w-full overflow-hidden rounded-full bg-app">
                          <div
                            className="h-full rounded-full bg-accent transition-[width] duration-300"
                            style={{ width: `${pct}%` }}
                          />
                        </div>
                        {st.blocked > 0 && (
                          <p className="ao-badge-danger inline-flex items-center gap-1 rounded border px-1.5 py-0.5 text-[10px] font-medium tabular-nums">
                            <AlertOctagon className="h-3 w-3" />
                            {st.blocked} bloqueada{st.blocked === 1 ? '' : 's'}
                          </p>
                        )}
                      </>
                    )}
                  </div>

                  {/* Avatares participantes */}
                  <div className="flex items-center justify-between gap-2 pt-1">
                    {participants.length > 0 ? (
                      <div className="flex -space-x-1.5 overflow-hidden">
                        {participants.slice(0, 5).map((m) => (
                          <Avatar
                            key={m.userId}
                            name={m.name}
                            src={m.avatarUrl}
                            size="xs"
                            className="ring-2 ring-surface"
                          />
                        ))}
                        {participants.length > 5 && (
                          <span className="inline-flex h-5 w-5 items-center justify-center rounded-full bg-app text-[9px] font-semibold text-text-secondary ring-2 ring-surface">
                            +{participants.length - 5}
                          </span>
                        )}
                      </div>
                    ) : (
                      <span className="text-[11px] text-text-secondary/70">Sin tareas asignadas</span>
                    )}

                    {isOwner && (
                      <button
                        type="button"
                        disabled={deletingId === proj.id}
                        onClick={() => void handleDelete(proj)}
                        title="Eliminar proyecto"
                        className="rounded p-1.5 text-text-secondary hover:bg-red-50 hover:text-red-600 dark:hover:bg-red-950/40 dark:hover:text-red-400 cursor-pointer disabled:opacity-50"
                      >
                        {deletingId === proj.id ? (
                          <Loader2 className="h-3.5 w-3.5 animate-spin" />
                        ) : (
                          <Trash2 className="h-3.5 w-3.5" />
                        )}
                      </button>
                    )}
                  </div>

                  {/* Acciones rápidas */}
                  <div className="mt-auto grid grid-cols-3 gap-1.5 border-t border-border-subtle pt-3">
                    <button
                      type="button"
                      onClick={() => handleOpenBoard(proj)}
                      className="inline-flex items-center justify-center gap-1 rounded-md bg-accent px-2 py-1.5 text-[11px] font-medium text-white hover:bg-accent-hover cursor-pointer"
                    >
                      <KanbanSquare className="h-3.5 w-3.5" />
                      Tablero
                    </button>
                    <button
                      type="button"
                      onClick={() => handleOpenChat(proj)}
                      className="inline-flex items-center justify-center gap-1 rounded-md border border-border-subtle bg-app px-2 py-1.5 text-[11px] font-medium text-text-primary hover:border-accent cursor-pointer"
                    >
                      <MessageCircle className="h-3.5 w-3.5" />
                      Chat
                    </button>
                    <button
                      type="button"
                      onClick={() => handleOpenSettings(proj)}
                      className="inline-flex items-center justify-center gap-1 rounded-md border border-border-subtle bg-app px-2 py-1.5 text-[11px] font-medium text-text-primary hover:border-accent cursor-pointer"
                    >
                      <Settings className="h-3.5 w-3.5" />
                      Ajustes
                    </button>
                  </div>
                </div>
              </article>
            );
          })}
        </div>
      )}
    </div>
  );
}
