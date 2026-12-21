import { useEffect, useState, type FormEvent } from 'react';
import {
  AlertOctagon,
  Check,
  CheckSquare,
  ExternalLink,
  GitCommitHorizontal,
  Loader2,
  MessageSquare,
  Plus,
  RotateCcw,
  Square,
  Trash2,
  X,
} from 'lucide-react';
import { itemApi } from '../api/endpoints';
import { useToast } from './ToastProvider';
import {
  FIBONACCI_POINTS,
  formatLocalDateTime,
  getInitials,
  isStoryPointsEnabled,
  PRIORITY_LABELS,
  STATUS_LABELS,
  toDateTimeLocalInput,
  TYPE_LABELS,
} from '../utils/methodology';
import type {
  BacklogItem,
  ItemStatus,
  ItemType,
  Priority,
  Project,
  TeamMember,
  UpdateItemRequest,
} from '../types/api';

interface TaskDetailDrawerProps {
  itemId: string | null;
  project: Project;
  members: TeamMember[];
  onClose: () => void;
  onItemChanged: (item: BacklogItem) => void;
  onItemDeleted: (item: BacklogItem) => void;
  onTransition: (item: BacklogItem, targetStatus: ItemStatus) => Promise<BacklogItem | null>;
}

const ITEM_TYPES: ItemType[] = ['STORY', 'TASK', 'BUG'];
const PRIORITIES: Priority[] = ['LOW', 'MEDIUM', 'HIGH', 'CRITICAL'];

export function TaskDetailDrawer({
  itemId,
  project,
  members,
  onClose,
  onItemChanged,
  onItemDeleted,
  onTransition,
}: TaskDetailDrawerProps) {
  const { showError, showSuccess } = useToast();
  const showStoryPoints = isStoryPointsEnabled(project.methodology);

  const [item, setItem] = useState<BacklogItem | null>(null);
  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState(false);

  const [title, setTitle] = useState('');
  const [description, setDescription] = useState('');
  const [type, setType] = useState<ItemType>('TASK');
  const [priority, setPriority] = useState<Priority>('MEDIUM');
  const [storyPoints, setStoryPoints] = useState<string>('');
  const [assigneeId, setAssigneeId] = useState<string>('');
  const [keywords, setKeywords] = useState<string[]>([]);
  const [keywordInput, setKeywordInput] = useState('');
  const [isBlocked, setIsBlocked] = useState(false);
  const [blockReason, setBlockReason] = useState('');
  const [scheduledStart, setScheduledStart] = useState('');
  const [scheduledEnd, setScheduledEnd] = useState('');

  const [newCheckText, setNewCheckText] = useState('');
  const [addingCheck, setAddingCheck] = useState(false);
  const [newComment, setNewComment] = useState('');
  const [addingComment, setAddingComment] = useState(false);
  const [deleting, setDeleting] = useState(false);
  const [confirmingLinkId, setConfirmingLinkId] = useState<string | null>(null);

  const hydrate = (data: BacklogItem) => {
    setItem(data);
    setTitle(data.title);
    setDescription(data.description ?? '');
    setType(data.type);
    setPriority(data.priority);
    setStoryPoints(data.storyPoints !== null && data.storyPoints !== undefined ? String(data.storyPoints) : '');
    setAssigneeId(data.assigneeId ?? '');
    setKeywords(data.keywords ?? []);
    setIsBlocked(Boolean(data.isBlocked));
    setBlockReason(data.blockReason ?? '');
    setScheduledStart(toDateTimeLocalInput(data.scheduledStart));
    setScheduledEnd(toDateTimeLocalInput(data.scheduledEnd));
  };

  useEffect(() => {
    if (!itemId) {
      setItem(null);
      return;
    }
    let active = true;
    setLoading(true);
    itemApi
      .getItem(itemId)
      .then((data) => {
        if (active) hydrate(data);
      })
      .catch((err) => {
        if (active) {
          showError(err, 'No se pudo cargar la tarea.');
          onClose();
        }
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [itemId, onClose, showError]);

  if (!itemId) return null;

  const handleSave = async (e: FormEvent) => {
    e.preventDefault();
    if (!item || !title.trim()) return;
    setSaving(true);
    try {
      const payload: UpdateItemRequest = {
        title: title.trim(),
        description: description,
        type,
        priority,
        keywords,
        isBlocked,
        blockReason: isBlocked ? blockReason.trim() : '',
        scheduledStart: scheduledStart ? new Date(scheduledStart).toISOString() : undefined,
        scheduledEnd: scheduledEnd ? new Date(scheduledEnd).toISOString() : undefined,
        version: item.version,
      };
      if (showStoryPoints && storyPoints) {
        payload.storyPoints = Number(storyPoints);
      }
      if (!assigneeId && item.assigneeId) {
        payload.unassign = true;
      } else if (assigneeId && assigneeId !== item.assigneeId) {
        payload.assigneeId = assigneeId;
      }
      const updated = await itemApi.updateItem(item.id, payload);
      hydrate(updated);
      onItemChanged(updated);
      showSuccess('Cambios guardados.');
    } catch (err) {
      showError(err, 'No se pudieron guardar los cambios.');
    } finally {
      setSaving(false);
    }
  };

  const handleReviewAction = async (targetStatus: ItemStatus) => {
    if (!item) return;
    const updated = await onTransition(item, targetStatus);
    if (updated) {
      hydrate(updated);
    }
  };

  const handleAddKeyword = () => {
    const tag = keywordInput.trim();
    if (!tag || keywords.includes(tag)) {
      setKeywordInput('');
      return;
    }
    setKeywords((prev) => [...prev, tag]);
    setKeywordInput('');
  };

  const handleAddChecklist = async (e: FormEvent) => {
    e.preventDefault();
    if (!item || !newCheckText.trim()) return;
    setAddingCheck(true);
    try {
      const created = await itemApi.addChecklistItem(item.id, { text: newCheckText.trim() });
      const nextChecklist = [...item.checklist, created];
      const updated: BacklogItem = {
        ...item,
        checklist: nextChecklist,
        checklistTotal: nextChecklist.length,
        checklistCompleted: nextChecklist.filter((c) => c.isCompleted).length,
      };
      setItem(updated);
      onItemChanged(updated);
      setNewCheckText('');
    } catch (err) {
      showError(err, 'No se pudo añadir el elemento a la checklist.');
    } finally {
      setAddingCheck(false);
    }
  };

  const handleToggleChecklist = async (checkId: string, current: boolean) => {
    if (!item) return;
    try {
      const saved = await itemApi.updateChecklistItem(checkId, { isCompleted: !current });
      const nextChecklist = item.checklist.map((c) => (c.id === checkId ? saved : c));
      const updated: BacklogItem = {
        ...item,
        checklist: nextChecklist,
        checklistTotal: nextChecklist.length,
        checklistCompleted: nextChecklist.filter((c) => c.isCompleted).length,
      };
      setItem(updated);
      onItemChanged(updated);
    } catch (err) {
      showError(err, 'No se pudo actualizar la checklist.');
    }
  };

  const handleAddComment = async (e: FormEvent) => {
    e.preventDefault();
    if (!item || !newComment.trim()) return;
    setAddingComment(true);
    try {
      const comment = await itemApi.addComment(item.id, { content: newComment.trim() });
      const updated: BacklogItem = {
        ...item,
        comments: [...item.comments, comment],
      };
      setItem(updated);
      onItemChanged(updated);
      setNewComment('');
    } catch (err) {
      showError(err, 'No se pudo enviar el comentario.');
    } finally {
      setAddingComment(false);
    }
  };

  const handleDelete = async () => {
    if (!item) return;
    setDeleting(true);
    try {
      await itemApi.deleteItem(item.id);
      onItemDeleted(item);
      onClose();
    } catch (err) {
      showError(err, 'No se pudo eliminar la tarea.');
    } finally {
      setDeleting(false);
    }
  };

  const handleConfirmCommit = async (linkId: string) => {
    if (!item) return;
    setConfirmingLinkId(linkId);
    try {
      const updated = await itemApi.confirmCommitLink(item.id, linkId);
      hydrate(updated);
      onItemChanged(updated);
      showSuccess('Commit confirmado y enlazado.');
    } catch (err) {
      showError(err, 'No se pudo confirmar el enlace del commit.');
    } finally {
      setConfirmingLinkId(null);
    }
  };

  const suggestedCommits = (item?.commitLinks ?? []).filter((l) => l.status === 'SUGGESTED');
  const linkedCommits = (item?.commitLinks ?? []).filter((l) => l.status === 'LINKED');

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-label="Detalle de tarea"
      className="fixed inset-0 z-40 flex justify-end bg-black/35"
      onClick={onClose}
    >
      <aside
        className="flex h-full w-full max-w-xl flex-col border-l border-border-subtle bg-surface"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="flex items-center justify-between border-b border-border-subtle px-5 py-3.5">
          <div className="flex items-center gap-2.5 min-w-0">
            <span className="font-mono text-xs font-semibold text-text-secondary">
              {item?.itemKey ?? '…'}
            </span>
            {item && (
              <span className="rounded border border-border-subtle bg-app px-2 py-0.5 text-[11px] font-medium text-text-primary">
                {STATUS_LABELS[item.status]}
              </span>
            )}
          </div>
          <div className="flex items-center gap-1.5">
            {item && (
              <button
                type="button"
                onClick={handleDelete}
                disabled={deleting}
                title="Eliminar tarea"
                aria-label="Eliminar tarea"
                className="inline-flex h-8 w-8 items-center justify-center rounded-md text-text-secondary transition-colors hover:bg-red-50 hover:text-red-600 dark:hover:bg-red-950/40 dark:hover:text-red-400 cursor-pointer"
              >
                <Trash2 className="h-4 w-4" />
              </button>
            )}
            <button
              type="button"
              onClick={onClose}
              aria-label="Cerrar panel"
              className="inline-flex h-8 w-8 items-center justify-center rounded-md text-text-secondary transition-colors hover:bg-app hover:text-text-primary cursor-pointer"
            >
              <X className="h-4 w-4" />
            </button>
          </div>
        </div>

        {loading || !item ? (
          <div className="flex flex-1 items-center justify-center text-sm text-text-secondary">
            <Loader2 className="mr-2 h-4 w-4 animate-spin text-accent" />
            Cargando detalle…
          </div>
        ) : (
          <div className="flex-1 overflow-y-auto px-5 py-4 space-y-6">
            {/* Acciones rápidas de revisión */}
            {item.status === 'IN_REVIEW' && (
              <div className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-sky-200 bg-sky-50/70 p-3 dark:border-sky-900/70 dark:bg-sky-950/30">
                <p className="text-xs font-medium text-sky-900 dark:text-sky-200">
                  Esta tarea está pendiente de revisión.
                </p>
                <div className="flex items-center gap-2">
                  <button
                    type="button"
                    onClick={() => void handleReviewAction('IN_PROGRESS')}
                    className="inline-flex items-center gap-1.5 rounded-md border border-border-subtle bg-surface px-2.5 py-1.5 text-xs font-medium text-text-primary hover:bg-app cursor-pointer"
                  >
                    <RotateCcw className="h-3.5 w-3.5" />
                    Pedir cambios
                  </button>
                  <button
                    type="button"
                    onClick={() => void handleReviewAction('DONE')}
                    className="inline-flex items-center gap-1.5 rounded-md bg-accent px-2.5 py-1.5 text-xs font-medium text-white hover:bg-accent-hover cursor-pointer"
                  >
                    <Check className="h-3.5 w-3.5" />
                    Aprobar
                  </button>
                </div>
              </div>
            )}

            {/* Formulario de campos */}
            <form onSubmit={handleSave} className="space-y-4">
              <div>
                <label htmlFor="drawer-title" className="block text-xs font-medium text-text-secondary">
                  Título
                </label>
                <input
                  id="drawer-title"
                  type="text"
                  required
                  value={title}
                  onChange={(e) => setTitle(e.target.value)}
                  className="mt-1 w-full rounded-md border border-border-subtle bg-app px-3 py-2 text-sm font-medium text-text-primary outline-none focus:border-accent"
                />
              </div>

              <div>
                <label htmlFor="drawer-desc" className="block text-xs font-medium text-text-secondary">
                  Descripción
                </label>
                <textarea
                  id="drawer-desc"
                  rows={3}
                  value={description}
                  onChange={(e) => setDescription(e.target.value)}
                  placeholder="Añade contexto o criterios de aceptación…"
                  className="mt-1 w-full rounded-md border border-border-subtle bg-app px-3 py-2 text-sm text-text-primary outline-none focus:border-accent"
                />
              </div>

              <div className="grid grid-cols-2 gap-3 sm:grid-cols-3">
                <div>
                  <label htmlFor="drawer-type" className="block text-xs font-medium text-text-secondary">
                    Tipo
                  </label>
                  <select
                    id="drawer-type"
                    value={type}
                    onChange={(e) => setType(e.target.value as ItemType)}
                    className="mt-1 w-full rounded-md border border-border-subtle bg-app px-2.5 py-2 text-xs text-text-primary outline-none focus:border-accent"
                  >
                    {ITEM_TYPES.map((t) => (
                      <option key={t} value={t}>
                        {TYPE_LABELS[t]}
                      </option>
                    ))}
                  </select>
                </div>

                <div>
                  <label
                    htmlFor="drawer-priority"
                    className="block text-xs font-medium text-text-secondary"
                  >
                    Prioridad
                  </label>
                  <select
                    id="drawer-priority"
                    value={priority}
                    onChange={(e) => setPriority(e.target.value as Priority)}
                    className="mt-1 w-full rounded-md border border-border-subtle bg-app px-2.5 py-2 text-xs text-text-primary outline-none focus:border-accent"
                  >
                    {PRIORITIES.map((p) => (
                      <option key={p} value={p}>
                        {PRIORITY_LABELS[p]}
                      </option>
                    ))}
                  </select>
                </div>

                {showStoryPoints && (
                  <div>
                    <label htmlFor="drawer-sp" className="block text-xs font-medium text-text-secondary">
                      Story points
                    </label>
                    <select
                      id="drawer-sp"
                      value={storyPoints}
                      onChange={(e) => setStoryPoints(e.target.value)}
                      className="mt-1 w-full rounded-md border border-border-subtle bg-app px-2.5 py-2 text-xs tabular-nums text-text-primary outline-none focus:border-accent"
                    >
                      <option value="">Sin estimar</option>
                      {FIBONACCI_POINTS.map((pt) => (
                        <option key={pt} value={pt}>
                          {pt}
                        </option>
                      ))}
                    </select>
                  </div>
                )}
              </div>

              <div>
                <label
                  htmlFor="drawer-assignee"
                  className="block text-xs font-medium text-text-secondary"
                >
                  Responsable
                </label>
                <select
                  id="drawer-assignee"
                  value={assigneeId}
                  onChange={(e) => setAssigneeId(e.target.value)}
                  className="mt-1 w-full rounded-md border border-border-subtle bg-app px-2.5 py-2 text-xs text-text-primary outline-none focus:border-accent"
                >
                  <option value="">Sin asignar</option>
                  {members.map((member) => (
                    <option key={member.userId} value={member.userId}>
                      {member.name}
                    </option>
                  ))}
                </select>
              </div>

              {/* Keywords / tags */}
              <div>
                <label
                  htmlFor="drawer-keywords"
                  className="block text-xs font-medium text-text-secondary"
                >
                  Palabras clave (tags)
                </label>
                <div className="mt-1 flex gap-2">
                  <input
                    id="drawer-keywords"
                    type="text"
                    value={keywordInput}
                    onChange={(e) => setKeywordInput(e.target.value)}
                    onKeyDown={(e) => {
                      if (e.key === 'Enter') {
                        e.preventDefault();
                        handleAddKeyword();
                      }
                    }}
                    placeholder="ej. auth, login"
                    className="flex-1 rounded-md border border-border-subtle bg-app px-2.5 py-1.5 text-xs text-text-primary outline-none focus:border-accent"
                  />
                  <button
                    type="button"
                    onClick={handleAddKeyword}
                    className="rounded-md border border-border-subtle bg-surface px-2.5 py-1.5 text-xs font-medium text-text-primary hover:bg-app cursor-pointer"
                  >
                    Añadir
                  </button>
                </div>
                {keywords.length > 0 && (
                  <div className="mt-2 flex flex-wrap gap-1.5">
                    {keywords.map((tag) => (
                      <span
                        key={tag}
                        className="inline-flex items-center gap-1 rounded border border-border-subtle bg-app px-2 py-0.5 text-[11px] text-text-primary"
                      >
                        {tag}
                        <button
                          type="button"
                          onClick={() => setKeywords((prev) => prev.filter((k) => k !== tag))}
                          aria-label={`Quitar ${tag}`}
                          className="text-text-secondary hover:text-text-primary cursor-pointer"
                        >
                          <X className="h-3 w-3" />
                        </button>
                      </span>
                    ))}
                  </div>
                )}
              </div>

              {/* Fechas programadas */}
              <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                <div>
                  <label htmlFor="drawer-start" className="block text-xs font-medium text-text-secondary">
                    Inicio programado
                  </label>
                  <input
                    id="drawer-start"
                    type="datetime-local"
                    value={scheduledStart}
                    onChange={(e) => setScheduledStart(e.target.value)}
                    className="mt-1 w-full rounded-md border border-border-subtle bg-app px-2.5 py-1.5 text-xs text-text-primary outline-none focus:border-accent"
                  />
                </div>
                <div>
                  <label htmlFor="drawer-end" className="block text-xs font-medium text-text-secondary">
                    Fin programado
                  </label>
                  <input
                    id="drawer-end"
                    type="datetime-local"
                    value={scheduledEnd}
                    onChange={(e) => setScheduledEnd(e.target.value)}
                    className="mt-1 w-full rounded-md border border-border-subtle bg-app px-2.5 py-1.5 text-xs text-text-primary outline-none focus:border-accent"
                  />
                </div>
              </div>

              {/* Bloqueo */}
              <div
                className={`rounded-lg border p-3 ${
                  isBlocked
                    ? 'border-red-300 bg-red-50/50 dark:border-red-900/70 dark:bg-red-950/20'
                    : 'border-border-subtle bg-app/60'
                }`}
              >
                <label className="flex cursor-pointer items-center gap-2 text-xs font-medium text-text-primary">
                  <input
                    type="checkbox"
                    checked={isBlocked}
                    onChange={(e) => setIsBlocked(e.target.checked)}
                    className="h-4 w-4 accent-red-600"
                  />
                  <AlertOctagon className="h-3.5 w-3.5 text-red-600 dark:text-red-400" />
                  Tarea bloqueada
                </label>
                {isBlocked && (
                  <input
                    type="text"
                    value={blockReason}
                    onChange={(e) => setBlockReason(e.target.value)}
                    placeholder="Motivo del bloqueo…"
                    className="mt-2 w-full rounded-md border border-red-200 bg-surface px-2.5 py-1.5 text-xs text-text-primary outline-none focus:border-red-500 dark:border-red-900/70"
                  />
                )}
              </div>

              <div className="flex justify-end">
                <button
                  type="submit"
                  disabled={saving}
                  className="inline-flex items-center gap-2 rounded-md bg-accent px-4 py-2 text-xs font-medium text-white transition-colors hover:bg-accent-hover disabled:opacity-60 cursor-pointer"
                >
                  {saving && <Loader2 className="h-3.5 w-3.5 animate-spin" />}
                  Guardar cambios
                </button>
              </div>
            </form>

            {/* Checklist */}
            <section className="border-t border-border-subtle pt-5">
              <div className="flex items-center justify-between">
                <h3 className="flex items-center gap-2 text-xs font-semibold uppercase tracking-wide text-text-primary">
                  <CheckSquare className="h-4 w-4 text-text-secondary" />
                  Checklist
                </h3>
                <span className="text-xs text-text-secondary tabular-nums">
                  {item.checklistCompleted}/{item.checklistTotal}
                </span>
              </div>

              <div className="mt-3 space-y-1.5">
                {item.checklist.length === 0 ? (
                  <p className="text-xs text-text-secondary">Sin subtareas aún.</p>
                ) : (
                  item.checklist.map((check) => (
                    <button
                      key={check.id}
                      type="button"
                      onClick={() => void handleToggleChecklist(check.id, check.isCompleted)}
                      className="flex w-full items-center gap-2.5 rounded-md px-2 py-1.5 text-left text-sm transition-colors hover:bg-app cursor-pointer"
                    >
                      {check.isCompleted ? (
                        <CheckSquare className="h-4 w-4 shrink-0 text-accent" />
                      ) : (
                        <Square className="h-4 w-4 shrink-0 text-text-secondary" />
                      )}
                      <span
                        className={
                          check.isCompleted
                            ? 'text-text-secondary line-through'
                            : 'text-text-primary'
                        }
                      >
                        {check.text}
                      </span>
                    </button>
                  ))
                )}
              </div>

              <form onSubmit={handleAddChecklist} className="mt-3 flex gap-2">
                <input
                  type="text"
                  value={newCheckText}
                  onChange={(e) => setNewCheckText(e.target.value)}
                  placeholder="Añadir ítem de checklist…"
                  className="flex-1 rounded-md border border-border-subtle bg-app px-2.5 py-1.5 text-xs text-text-primary outline-none focus:border-accent"
                />
                <button
                  type="submit"
                  disabled={addingCheck || !newCheckText.trim()}
                  className="inline-flex items-center gap-1 rounded-md border border-border-subtle bg-surface px-2.5 py-1.5 text-xs font-medium text-text-primary hover:bg-app disabled:opacity-50 cursor-pointer"
                >
                  <Plus className="h-3.5 w-3.5" />
                  Añadir
                </button>
              </form>
            </section>

            {/* GitHub commits */}
            <section className="border-t border-border-subtle pt-5 space-y-3">
              <div className="flex items-center justify-between">
                <h3 className="flex items-center gap-2 text-xs font-semibold uppercase tracking-wide text-text-primary">
                  <GitCommitHorizontal className="h-4 w-4 text-text-secondary" />
                  GitHub
                </h3>
                {item.latestCommitUrl && (
                  <a
                    href={item.latestCommitUrl}
                    target="_blank"
                    rel="noopener noreferrer"
                    className="inline-flex items-center gap-1 rounded-md border border-border-subtle bg-app px-2.5 py-1 text-[11px] font-medium text-text-primary hover:border-accent hover:text-accent"
                  >
                    Ver código ↗
                    <ExternalLink className="h-3 w-3 opacity-75" />
                  </a>
                )}
              </div>

              {suggestedCommits.length > 0 && (
                <div className="space-y-2">
                  {suggestedCommits.map((link) => (
                    <div
                      key={link.id}
                      className="rounded-lg border border-amber-300 bg-amber-50/70 p-3 dark:border-amber-900/70 dark:bg-amber-950/30"
                    >
                      <div className="flex items-start justify-between gap-2">
                        <div className="min-w-0">
                          <p className="text-[11px] font-semibold uppercase tracking-wide text-amber-900 dark:text-amber-200">
                            Commit sugerido · score {Number(link.matchScore).toFixed(3)}
                          </p>
                          <p className="mt-1 text-xs font-medium text-text-primary break-words">
                            {link.commitMessage}
                          </p>
                          <p className="mt-1 font-mono text-[10px] text-text-secondary">
                            {link.commitSha.slice(0, 7)} · {link.branch}
                          </p>
                        </div>
                      </div>
                      <div className="mt-2.5 flex flex-wrap items-center gap-2">
                        <button
                          type="button"
                          disabled={confirmingLinkId === link.id}
                          onClick={() => void handleConfirmCommit(link.id)}
                          className="inline-flex items-center gap-1.5 rounded-md bg-accent px-2.5 py-1.5 text-xs font-medium text-white hover:bg-accent-hover disabled:opacity-60 cursor-pointer"
                        >
                          {confirmingLinkId === link.id ? (
                            <Loader2 className="h-3.5 w-3.5 animate-spin" />
                          ) : (
                            <Check className="h-3.5 w-3.5" />
                          )}
                          Confirmar enlace
                        </button>
                        <a
                          href={link.compareUrl || link.commitUrl}
                          target="_blank"
                          rel="noopener noreferrer"
                          className="inline-flex items-center gap-1 rounded-md border border-border-subtle bg-surface px-2.5 py-1.5 text-xs font-medium text-text-primary hover:bg-app"
                        >
                          Ver código ↗
                        </a>
                      </div>
                    </div>
                  ))}
                </div>
              )}

              {linkedCommits.length === 0 && suggestedCommits.length === 0 ? (
                <p className="text-xs text-text-secondary">
                  Sin commits vinculados todavía.
                </p>
              ) : (
                linkedCommits.length > 0 && (
                  <div className="space-y-2">
                    {linkedCommits.map((link) => (
                      <div
                        key={link.id}
                        className="flex items-start justify-between gap-3 rounded-md border border-border-subtle bg-app p-2.5"
                      >
                        <div className="min-w-0">
                          <p className="text-xs font-medium text-text-primary break-words">
                            {link.commitMessage}
                          </p>
                          <p className="mt-0.5 font-mono text-[10px] text-text-secondary">
                            {link.commitSha.slice(0, 7)} · {link.branch} · score{' '}
                            {Number(link.matchScore).toFixed(3)}
                          </p>
                        </div>
                        <a
                          href={link.compareUrl || link.commitUrl}
                          target="_blank"
                          rel="noopener noreferrer"
                          className="inline-flex shrink-0 items-center gap-1 rounded-md border border-border-subtle bg-surface px-2 py-1 text-[11px] font-medium text-text-primary hover:border-accent hover:text-accent"
                        >
                          Ver código ↗
                        </a>
                      </div>
                    ))}
                  </div>
                )
              )}
            </section>

            {/* Comentarios (chatter) */}
            <section className="border-t border-border-subtle pt-5">
              <h3 className="flex items-center gap-2 text-xs font-semibold uppercase tracking-wide text-text-primary">
                <MessageSquare className="h-4 w-4 text-text-secondary" />
                Comentarios ({item.comments.length})
              </h3>

              <div className="mt-3 space-y-3">
                {item.comments.length === 0 ? (
                  <p className="text-xs text-text-secondary">
                    Sin comentarios todavía. Inicia la conversación.
                  </p>
                ) : (
                  item.comments.map((comment) => (
                    <div key={comment.id} className="rounded-md border border-border-subtle bg-app p-3">
                      <div className="flex items-center justify-between gap-2">
                        <div className="flex items-center gap-2">
                          <span className="inline-flex h-5 w-5 items-center justify-center rounded-full bg-accent/15 text-[10px] font-semibold text-accent">
                            {getInitials(comment.authorName)}
                          </span>
                          <span className="text-xs font-medium text-text-primary">
                            {comment.authorName}
                          </span>
                        </div>
                        <span className="text-[11px] text-text-secondary">
                          {formatLocalDateTime(comment.createdAt)}
                        </span>
                      </div>
                      <p className="mt-2 whitespace-pre-wrap text-xs leading-relaxed text-text-primary">
                        {comment.content}
                      </p>
                    </div>
                  ))
                )}
              </div>

              <form onSubmit={handleAddComment} className="mt-3 space-y-2">
                <textarea
                  rows={2}
                  value={newComment}
                  onChange={(e) => setNewComment(e.target.value)}
                  placeholder="Escribe un comentario…"
                  className="w-full rounded-md border border-border-subtle bg-app px-2.5 py-2 text-xs text-text-primary outline-none focus:border-accent"
                />
                <div className="flex justify-end">
                  <button
                    type="submit"
                    disabled={addingComment || !newComment.trim()}
                    className="rounded-md bg-accent px-3 py-1.5 text-xs font-medium text-white hover:bg-accent-hover disabled:opacity-50 cursor-pointer"
                  >
                    {addingComment ? 'Enviando…' : 'Comentar'}
                  </button>
                </div>
              </form>
            </section>
          </div>
        )}
      </aside>
    </div>
  );
}
