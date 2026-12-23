import { useEffect, useState } from 'react';
import { ClipboardCopy, Loader2, MessageCircle, Sparkles, User, Users, X } from 'lucide-react';
import { chatApi, projectApi } from '../api/endpoints';
import { useToast } from './ToastProvider';
import type { DailyStandupResponse, Project, Team } from '../types/api';

interface DailyStandupModalProps {
  open: boolean;
  team: Team;
  project: Project;
  onClose: () => void;
}

export function DailyStandupModal({ open, team, project, onClose }: DailyStandupModalProps) {
  const { showError, showSuccess } = useToast();
  const [scope, setScope] = useState<'me' | 'team'>('me');
  const [loading, setLoading] = useState(false);
  const [publishing, setPublishing] = useState(false);
  const [summary, setSummary] = useState<DailyStandupResponse | null>(null);
  const [draft, setDraft] = useState('');

  useEffect(() => {
    if (!open) return;
    let active = true;
    setLoading(true);
    projectApi
      .getDailyStandup(project.id, scope)
      .then((data) => {
        if (!active) return;
        setSummary(data);
        setDraft(data.markdown);
      })
      .catch((err) => {
        if (active) showError(err, 'No se pudo generar el resumen Daily.');
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [open, project.id, scope, showError]);

  if (!open) return null;

  const handleCopy = async () => {
    try {
      await navigator.clipboard.writeText(draft);
      showSuccess('Resumen Daily copiado.');
    } catch {
      showError(new Error('No se pudo copiar el texto.'));
    }
  };

  const handlePublish = async () => {
    if (!draft.trim()) return;
    setPublishing(true);
    try {
      await chatApi.sendMessage(team.id, {
        channelType: 'PROJECT',
        projectId: project.id,
        content: draft.trim(),
      });
      showSuccess(`Daily publicada en #${project.name}.`);
      onClose();
    } catch (err) {
      showError(err, 'No se pudo publicar la Daily en el canal del proyecto.');
    } finally {
      setPublishing(false);
    }
  };

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-label="Generar Daily Standup"
      className="fixed inset-0 z-40 flex items-center justify-center bg-black/40 p-4"
      onClick={onClose}
    >
      <div
        className="w-full max-w-2xl rounded-lg border border-border-subtle bg-surface p-5 space-y-4"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="flex items-start justify-between gap-3 border-b border-border-subtle pb-3">
          <div>
            <div className="flex items-center gap-2">
              <Sparkles className="h-4 w-4 text-accent" />
              <h2 className="text-base font-semibold text-text-primary">Daily Standup</h2>
            </div>
            <p className="mt-0.5 text-xs text-text-secondary">
              Generado automáticamente desde el historial de actividad, tareas en progreso y bloqueos.
            </p>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Cerrar modal"
            className="text-text-secondary hover:text-text-primary cursor-pointer"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="inline-flex rounded-md border border-border-subtle bg-app p-0.5 text-xs">
            <button
              type="button"
              onClick={() => setScope('me')}
              className={`inline-flex items-center gap-1.5 rounded px-3 py-1.5 font-medium cursor-pointer ${
                scope === 'me'
                  ? 'bg-surface text-accent shadow-xs'
                  : 'text-text-secondary hover:text-text-primary'
              }`}
            >
              <User className="h-3.5 w-3.5" />
              Mi Daily
            </button>
            <button
              type="button"
              onClick={() => setScope('team')}
              className={`inline-flex items-center gap-1.5 rounded px-3 py-1.5 font-medium cursor-pointer ${
                scope === 'team'
                  ? 'bg-surface text-accent shadow-xs'
                  : 'text-text-secondary hover:text-text-primary'
              }`}
            >
              <Users className="h-3.5 w-3.5" />
              Equipo
            </button>
          </div>

          {summary && (
            <div className="flex items-center gap-2 text-[11px] tabular-nums">
              <span className="rounded border border-border-subtle bg-app px-2 py-0.5 text-text-secondary">
                Ayer: <strong className="text-text-primary">{summary.yesterday.length}</strong>
              </span>
              <span className="rounded border border-border-subtle bg-app px-2 py-0.5 text-text-secondary">
                Hoy: <strong className="text-text-primary">{summary.today.length}</strong>
              </span>
              <span className="rounded border border-border-subtle bg-app px-2 py-0.5 text-text-secondary">
                Bloqueos:{' '}
                <strong className={summary.blockers.length > 0 ? 'text-red-600 dark:text-red-400' : 'text-text-primary'}>
                  {summary.blockers.length}
                </strong>
              </span>
            </div>
          )}
        </div>

        {loading ? (
          <div className="flex h-56 items-center justify-center rounded-md border border-border-subtle bg-app text-xs text-text-secondary">
            <Loader2 className="mr-2 h-4 w-4 animate-spin text-accent" />
            Generando resumen…
          </div>
        ) : (
          <div>
            <label htmlFor="daily-draft" className="block text-xs font-medium text-text-secondary">
              Mensaje (puedes editarlo antes de publicar)
            </label>
            <textarea
              id="daily-draft"
              rows={10}
              value={draft}
              onChange={(e) => setDraft(e.target.value)}
              className="mt-1.5 w-full rounded-md border border-border-subtle bg-app px-3 py-2.5 font-mono text-xs leading-relaxed text-text-primary outline-none focus:border-accent"
            />
          </div>
        )}

        <div className="flex flex-wrap items-center justify-end gap-2 border-t border-border-subtle pt-3">
          <button
            type="button"
            onClick={onClose}
            className="rounded-md border border-border-subtle bg-surface px-3.5 py-2 text-xs font-medium text-text-secondary hover:text-text-primary cursor-pointer"
          >
            Cancelar
          </button>
          <button
            type="button"
            disabled={loading || !draft.trim()}
            onClick={() => void handleCopy()}
            className="inline-flex items-center gap-1.5 rounded-md border border-border-subtle bg-app px-3.5 py-2 text-xs font-medium text-text-primary hover:border-accent hover:text-accent disabled:opacity-50 cursor-pointer"
          >
            <ClipboardCopy className="h-3.5 w-3.5" />
            Copiar Markdown
          </button>
          <button
            type="button"
            disabled={loading || publishing || !draft.trim()}
            onClick={() => void handlePublish()}
            className="inline-flex items-center gap-1.5 rounded-md bg-accent px-4 py-2 text-xs font-medium text-white hover:bg-accent-hover disabled:opacity-50 cursor-pointer"
          >
            {publishing ? (
              <Loader2 className="h-3.5 w-3.5 animate-spin" />
            ) : (
              <MessageCircle className="h-3.5 w-3.5" />
            )}
            Publicar en #{project.name}
          </button>
        </div>
      </div>
    </div>
  );
}
