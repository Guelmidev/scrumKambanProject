import { useEffect, useRef, useState, type ClipboardEvent, type DragEvent, type FormEvent } from 'react';
import {
  AlertOctagon,
  Check,
  CheckSquare,
  Download,
  ExternalLink,
  FileText,
  GitCommitHorizontal,
  Image as ImageIcon,
  Loader2,
  MessageSquare,
  Mic,
  Monitor,
  Paperclip,
  Plus,
  RotateCcw,
  Square,
  StopCircle,
  Trash2,
  Upload,
  X,
} from 'lucide-react';
import { itemApi } from '../api/endpoints';
import { useToast } from './ToastProvider';
import { Avatar } from './Avatar';
import { RichMarkdown } from './RichMarkdown';
import { AttachmentLightbox } from './AttachmentLightbox';
import {
  FIBONACCI_POINTS,
  formatLocalDateTime,
  isStoryPointsEnabled,
  PRIORITY_LABELS,
  STATUS_LABELS,
  toDateTimeLocalInput,
  TYPE_LABELS,
} from '../utils/methodology';
import type {
  Attachment,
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

function formatBytes(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
}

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
  const [descTab, setDescTab] = useState<'write' | 'preview'>('write');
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
  const [commentTab, setCommentTab] = useState<'write' | 'preview'>('write');
  const [addingComment, setAddingComment] = useState(false);
  const [deleting, setDeleting] = useState(false);
  const [commitBusyId, setCommitBusyId] = useState<string | null>(null);

  // Media / Attachments state
  const [uploading, setUploading] = useState(false);
  const [dragOverFiles, setDragOverFiles] = useState(false);
  const [lightboxIndex, setLightboxIndex] = useState<number | null>(null);
  const fileInputRef = useRef<HTMLInputElement>(null);

  // Recording state (voice / screen clip)
  const [recordingMode, setRecordingMode] = useState<'audio' | 'screen' | null>(null);
  const recorderRef = useRef<MediaRecorder | null>(null);
  const streamRef = useRef<MediaStream | null>(null);
  const chunksRef = useRef<BlobPart[]>([]);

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

  const stopActiveRecording = () => {
    if (recorderRef.current && recorderRef.current.state !== 'inactive') {
      recorderRef.current.stop();
    }
    if (streamRef.current) {
      streamRef.current.getTracks().forEach((t) => t.stop());
      streamRef.current = null;
    }
    setRecordingMode(null);
  };

  useEffect(() => {
    if (!itemId) {
      setItem(null);
      return;
    }
    let active = true;
    setLoading(true);
    setDescTab('write');
    setCommentTab('write');
    setLightboxIndex(null);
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
      if (streamRef.current) {
        streamRef.current.getTracks().forEach((t) => t.stop());
        streamRef.current = null;
      }
    };
  }, [itemId, onClose, showError]);

  if (!itemId) return null;

  const uploadFiles = async (files: File[]) => {
    if (!item || files.length === 0) return;
    setUploading(true);
    try {
      let nextAttachments = [...(item.attachments ?? [])];
      for (const file of files) {
        const uploaded = await itemApi.uploadAttachment(item.id, file);
        nextAttachments = [uploaded, ...nextAttachments];
      }
      const updated: BacklogItem = {
        ...item,
        attachments: nextAttachments,
        attachmentCount: nextAttachments.length,
      };
      setItem(updated);
      onItemChanged(updated);
      showSuccess(files.length === 1 ? 'Archivo adjuntado.' : `${files.length} archivos adjuntados.`);
    } catch (err) {
      showError(err, 'No se pudo subir el archivo.');
    } finally {
      setUploading(false);
    }
  };

  const handleFileDrop = (e: DragEvent<HTMLElement>) => {
    e.preventDefault();
    setDragOverFiles(false);
    const files = Array.from(e.dataTransfer.files);
    if (files.length > 0) {
      void uploadFiles(files);
    }
  };

  const handlePaste = (e: ClipboardEvent<HTMLElement>) => {
    const items = Array.from(e.clipboardData.items);
    const files: File[] = [];
    for (const it of items) {
      if (it.kind === 'file') {
        const f = it.getAsFile();
        if (f) files.push(f);
      }
    }
    if (files.length > 0) {
      void uploadFiles(files);
    }
  };

  const handleDeleteAttachment = async (attachmentId: string) => {
    if (!item) return;
    try {
      await itemApi.deleteAttachment(attachmentId);
      const nextAttachments = (item.attachments ?? []).filter((a) => a.id !== attachmentId);
      const clearedCover = item.coverAttachmentId === attachmentId;
      const updated: BacklogItem = {
        ...item,
        attachments: nextAttachments,
        attachmentCount: nextAttachments.length,
        coverAttachmentId: clearedCover ? null : item.coverAttachmentId,
        coverUrl: clearedCover ? null : item.coverUrl,
      };
      setItem(updated);
      onItemChanged(updated);
      setLightboxIndex(null);
      showSuccess('Adjunto eliminado.');
    } catch (err) {
      showError(err, 'No se pudo eliminar el adjunto.');
    }
  };

  const handleSetCover = async (attachmentId: string | null) => {
    if (!item) return;
    try {
      const updated = await itemApi.setCover(item.id, attachmentId);
      hydrate(updated);
      onItemChanged(updated);
      showSuccess(attachmentId ? 'Portada actualizada.' : 'Portada eliminada.');
    } catch (err) {
      showError(err, 'No se pudo actualizar la portada.');
    }
  };

  const startRecording = async (mode: 'audio' | 'screen') => {
    if (recordingMode) {
      stopActiveRecording();
      return;
    }
    if (!navigator.mediaDevices || typeof MediaRecorder === 'undefined') {
      showError(new Error('Tu navegador no soporta grabación multimedia.'));
      return;
    }
    try {
      const stream =
        mode === 'audio'
          ? await navigator.mediaDevices.getUserMedia({ audio: true })
          : await navigator.mediaDevices.getDisplayMedia({ video: true, audio: false });

      streamRef.current = stream;
      chunksRef.current = [];
      const mimeType = mode === 'audio' ? 'audio/webm' : 'video/webm';
      const recorder = MediaRecorder.isTypeSupported(mimeType)
        ? new MediaRecorder(stream, { mimeType })
        : new MediaRecorder(stream);

      recorder.ondataavailable = (ev) => {
        if (ev.data.size > 0) chunksRef.current.push(ev.data);
      };
      recorder.onstop = () => {
        const finalMime = recorder.mimeType || mimeType;
        const blob = new Blob(chunksRef.current, { type: finalMime });
        chunksRef.current = [];
        stream.getTracks().forEach((t) => t.stop());
        streamRef.current = null;
        setRecordingMode(null);
        if (blob.size > 0) {
          const ext = finalMime.includes('mp4') ? 'mp4' : 'webm';
          const fname = mode === 'audio' ? `nota-voz-${Date.now()}.${ext}` : `clip-pantalla-${Date.now()}.${ext}`;
          const file = new File([blob], fname, { type: finalMime.split(';')[0] });
          void uploadFiles([file]);
        }
      };

      // If user stops sharing screen from browser bar
      stream.getTracks()[0].addEventListener('ended', () => {
        if (recorder.state !== 'inactive') recorder.stop();
      });

      recorderRef.current = recorder;
      recorder.start();
      setRecordingMode(mode);
      showSuccess(mode === 'audio' ? 'Grabando nota de voz…' : 'Grabando pantalla…');
    } catch (err) {
      showError(err, mode === 'audio' ? 'No se pudo acceder al micrófono.' : 'No se pudo compartir la pantalla.');
    }
  };

  const handleSave = async (e: FormEvent) => {
    e.preventDefault();
    if (!item || !title.trim()) return;
    setSaving(true);
    try {
      const payload: UpdateItemRequest = {
        title: title.trim(),
        description,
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
    if (updated) hydrate(updated);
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
      setCommentTab('write');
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
    setCommitBusyId(linkId);
    try {
      const updated = await itemApi.confirmCommitLink(item.id, linkId);
      hydrate(updated);
      onItemChanged(updated);
      showSuccess('Commit confirmado y enlazado.');
    } catch (err) {
      showError(err, 'No se pudo confirmar el enlace del commit.');
    } finally {
      setCommitBusyId(null);
    }
  };

  const handleDismissCommit = async (linkId: string) => {
    if (!item) return;
    setCommitBusyId(linkId);
    try {
      const updated = await itemApi.dismissCommitLink(item.id, linkId);
      hydrate(updated);
      onItemChanged(updated);
      showSuccess('Sugerencia descartada.');
    } catch (err) {
      showError(err, 'No se pudo descartar la sugerencia.');
    } finally {
      setCommitBusyId(null);
    }
  };

  const suggestedCommits = (item?.commitLinks ?? []).filter((l) => l.status === 'SUGGESTED');
  const linkedCommits = (item?.commitLinks ?? []).filter((l) => l.status === 'LINKED');
  const attachments: Attachment[] = item?.attachments ?? [];
  const imageAttachments = attachments.filter((a) => a.isImage);
  const fileAttachments = attachments.filter((a) => !a.isImage);

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-label="Detalle de tarea"
      className="fixed inset-0 z-40 flex justify-end bg-black/35 backdrop-blur-[1px]"
      onClick={onClose}
    >
      <aside
        className="ao-popover flex h-full w-full max-w-xl flex-col border-l border-border-subtle bg-surface"
        onClick={(e) => e.stopPropagation()}
        onPaste={handlePaste}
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
            {/* Cover banner preview */}
            {item.coverUrl && (
              <div className="relative h-36 w-full overflow-hidden rounded-lg border border-border-subtle bg-app">
                <img
                  src={item.coverUrl}
                  alt={`Portada de ${item.itemKey}`}
                  className="h-full w-full object-cover"
                />
                <button
                  type="button"
                  onClick={() => void handleSetCover(null)}
                  className="absolute right-2 top-2 rounded-md bg-black/60 px-2 py-1 text-[11px] font-medium text-white hover:bg-black/80 cursor-pointer"
                >
                  Quitar portada
                </button>
              </div>
            )}

            {/* Acciones rápidas de revisión */}
            {item.status === 'IN_REVIEW' && (
              <div className="ao-badge-info flex flex-wrap items-center justify-between gap-3 rounded-lg border p-3">
                <p className="text-xs font-medium">Esta tarea está pendiente de revisión.</p>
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
                <div className="flex items-center justify-between">
                  <label htmlFor="drawer-desc" className="block text-xs font-medium text-text-secondary">
                    Descripción (Markdown + embeds)
                  </label>
                  <div className="inline-flex rounded-md border border-border-subtle bg-app p-0.5 text-[11px]">
                    <button
                      type="button"
                      onClick={() => setDescTab('write')}
                      className={`rounded px-2 py-0.5 font-medium transition-colors cursor-pointer ${
                        descTab === 'write' ? 'bg-surface text-text-primary shadow-xs' : 'text-text-secondary'
                      }`}
                    >
                      Escribir
                    </button>
                    <button
                      type="button"
                      onClick={() => setDescTab('preview')}
                      className={`rounded px-2 py-0.5 font-medium transition-colors cursor-pointer ${
                        descTab === 'preview' ? 'bg-surface text-text-primary shadow-xs' : 'text-text-secondary'
                      }`}
                    >
                      Vista previa
                    </button>
                  </div>
                </div>
                {descTab === 'write' ? (
                  <textarea
                    id="drawer-desc"
                    rows={4}
                    value={description}
                    onChange={(e) => setDescription(e.target.value)}
                    placeholder="Soporta Markdown, bloques de código y enlaces de YouTube, Loom o Figma… (Ctrl+V para pegar capturas)"
                    className="mt-1 w-full rounded-md border border-border-subtle bg-app px-3 py-2 text-sm text-text-primary outline-none focus:border-accent"
                  />
                ) : (
                  <div className="mt-1 min-h-[104px] rounded-md border border-border-subtle bg-app p-3">
                    {description.trim() ? (
                      <RichMarkdown content={description} />
                    ) : (
                      <p className="text-xs italic text-text-secondary">Sin descripción para previsualizar.</p>
                    )}
                  </div>
                )}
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
                  <label htmlFor="drawer-priority" className="block text-xs font-medium text-text-secondary">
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
                <label htmlFor="drawer-assignee" className="block text-xs font-medium text-text-secondary">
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
                <label htmlFor="drawer-keywords" className="block text-xs font-medium text-text-secondary">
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

            {/* Adjuntos & Media */}
            <section
              className="border-t border-border-subtle pt-5 space-y-3"
              onDragOver={(e) => {
                e.preventDefault();
                setDragOverFiles(true);
              }}
              onDragLeave={(e) => {
                if (!e.currentTarget.contains(e.relatedTarget as Node)) {
                  setDragOverFiles(false);
                }
              }}
              onDrop={handleFileDrop}
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <h3 className="flex items-center gap-2 text-xs font-semibold uppercase tracking-wide text-text-primary">
                  <Paperclip className="h-4 w-4 text-text-secondary" />
                  Adjuntos y media ({attachments.length})
                </h3>
                <div className="flex items-center gap-1.5">
                  <button
                    type="button"
                    onClick={() => void startRecording('audio')}
                    className={`inline-flex items-center gap-1 rounded-md border px-2 py-1 text-[11px] font-medium transition-colors cursor-pointer ${
                      recordingMode === 'audio'
                        ? 'ao-badge-danger'
                        : 'border-border-subtle bg-app text-text-primary hover:border-accent'
                    }`}
                    title="Grabar nota de voz"
                  >
                    {recordingMode === 'audio' ? (
                      <>
                        <StopCircle className="h-3 w-3" /> Detener
                      </>
                    ) : (
                      <>
                        <Mic className="h-3 w-3" /> Voz
                      </>
                    )}
                  </button>
                  <button
                    type="button"
                    onClick={() => void startRecording('screen')}
                    className={`inline-flex items-center gap-1 rounded-md border px-2 py-1 text-[11px] font-medium transition-colors cursor-pointer ${
                      recordingMode === 'screen'
                        ? 'ao-badge-danger'
                        : 'border-border-subtle bg-app text-text-primary hover:border-accent'
                    }`}
                    title="Grabar clip corto de pantalla"
                  >
                    {recordingMode === 'screen' ? (
                      <>
                        <StopCircle className="h-3 w-3" /> Detener
                      </>
                    ) : (
                      <>
                        <Monitor className="h-3 w-3" /> Pantalla
                      </>
                    )}
                  </button>
                  <button
                    type="button"
                    disabled={uploading}
                    onClick={() => fileInputRef.current?.click()}
                    className="inline-flex items-center gap-1 rounded-md border border-border-subtle bg-surface px-2.5 py-1 text-[11px] font-medium text-text-primary hover:border-accent disabled:opacity-50 cursor-pointer"
                  >
                    {uploading ? <Loader2 className="h-3 w-3 animate-spin" /> : <Upload className="h-3 w-3" />}
                    Subir
                  </button>
                  <input
                    ref={fileInputRef}
                    type="file"
                    multiple
                    accept="image/png,image/jpeg,image/webp,image/gif,application/pdf,text/plain,application/zip,audio/*,video/*"
                    className="hidden"
                    onChange={(e) => {
                      const files = Array.from(e.target.files ?? []);
                      if (files.length > 0) void uploadFiles(files);
                      e.target.value = '';
                    }}
                  />
                </div>
              </div>

              <div
                onClick={() => fileInputRef.current?.click()}
                className={`flex cursor-pointer items-center justify-center rounded-lg border border-dashed px-4 py-3 text-xs transition-colors ${
                  dragOverFiles
                    ? 'border-accent bg-accent/10 text-accent'
                    : 'border-border-subtle bg-app/50 text-text-secondary hover:border-accent/60'
                }`}
              >
                Arrastra archivos aquí, haz clic o pulsa <span className="mx-1 font-mono font-semibold">Ctrl+V</span> para pegar capturas.
              </div>

              {imageAttachments.length > 0 && (
                <div className="grid grid-cols-3 gap-2">
                  {imageAttachments.map((img, idx) => {
                    const isCover = item.coverAttachmentId === img.id;
                    return (
                      <div
                        key={img.id}
                        className="group relative overflow-hidden rounded-lg border border-border-subtle bg-app"
                      >
                        <button
                          type="button"
                          onClick={() => setLightboxIndex(idx)}
                          className="block h-20 w-full cursor-zoom-in"
                        >
                          <img
                            src={img.downloadUrl}
                            alt={img.originalFilename}
                            loading="lazy"
                            className="h-full w-full object-cover transition-transform duration-150 group-hover:scale-105"
                          />
                        </button>
                        <div className="flex items-center justify-between gap-1 px-1.5 py-1 text-[10px] bg-surface border-t border-border-subtle">
                          <button
                            type="button"
                            onClick={() => void handleSetCover(isCover ? null : img.id)}
                            title={isCover ? 'Quitar portada' : 'Usar como portada'}
                            className={`inline-flex items-center gap-0.5 rounded px-1 py-0.5 font-medium cursor-pointer ${
                              isCover ? 'bg-accent/15 text-accent' : 'text-text-secondary hover:text-text-primary'
                            }`}
                          >
                            <ImageIcon className="h-2.5 w-2.5" />
                            {isCover ? 'Portada' : 'Fijar'}
                          </button>
                          <button
                            type="button"
                            onClick={() => void handleDeleteAttachment(img.id)}
                            className="rounded p-0.5 text-text-secondary hover:text-red-500 cursor-pointer"
                            title="Eliminar imagen"
                          >
                            <Trash2 className="h-2.5 w-2.5" />
                          </button>
                        </div>
                      </div>
                    );
                  })}
                </div>
              )}

              {fileAttachments.length > 0 && (
                <div className="space-y-2">
                  {fileAttachments.map((att) => {
                    const isAudio = att.mimeType.startsWith('audio/');
                    const isVideo = att.mimeType.startsWith('video/');
                    return (
                      <div
                        key={att.id}
                        className="rounded-lg border border-border-subtle bg-app p-2.5 space-y-2"
                      >
                        <div className="flex items-center justify-between gap-2">
                          <div className="flex min-w-0 items-center gap-2">
                            <FileText className="h-4 w-4 shrink-0 text-text-secondary" />
                            <div className="min-w-0">
                              <p className="truncate text-xs font-medium text-text-primary">
                                {att.originalFilename}
                              </p>
                              <p className="text-[10px] text-text-secondary tabular-nums">
                                {formatBytes(att.sizeBytes)} · {att.uploadedByName}
                              </p>
                            </div>
                          </div>
                          <div className="flex items-center gap-1">
                            <a
                              href={att.downloadUrl}
                              download={att.originalFilename}
                              className="rounded p-1 text-text-secondary hover:bg-surface hover:text-accent"
                              title="Descargar"
                            >
                              <Download className="h-3.5 w-3.5" />
                            </a>
                            <button
                              type="button"
                              onClick={() => void handleDeleteAttachment(att.id)}
                              className="rounded p-1 text-text-secondary hover:bg-surface hover:text-red-500 cursor-pointer"
                              title="Eliminar"
                            >
                              <Trash2 className="h-3.5 w-3.5" />
                            </button>
                          </div>
                        </div>
                        {isAudio && (
                          <audio controls preload="metadata" src={att.downloadUrl} className="w-full h-8" />
                        )}
                        {isVideo && (
                          <video controls preload="metadata" src={att.downloadUrl} className="w-full max-h-48 rounded bg-black" />
                        )}
                      </div>
                    );
                  })}
                </div>
              )}
            </section>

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
                    Ver código
                    <ExternalLink className="h-3 w-3 opacity-75" />
                  </a>
                )}
              </div>

              {suggestedCommits.length > 0 && (
                <div className="space-y-2">
                  {suggestedCommits.map((link) => (
                    <div key={link.id} className="ao-badge-warn rounded-lg border p-3">
                      <div className="min-w-0">
                        <p className="text-[11px] font-semibold uppercase tracking-wide tabular-nums">
                          Commit sugerido · score {Number(link.matchScore).toFixed(3)}
                        </p>
                        <p className="mt-1 text-xs font-medium text-text-primary break-words">
                          {link.commitMessage}
                        </p>
                        <p className="mt-1 font-mono text-[10px] text-text-secondary">
                          {link.commitSha.slice(0, 7)} · {link.branch}
                          {link.filesChanged !== null && ` · ${link.filesChanged} archivo(s)`}
                        </p>
                      </div>
                      <div className="mt-2.5 flex flex-wrap items-center gap-2">
                        <button
                          type="button"
                          disabled={commitBusyId === link.id}
                          onClick={() => void handleConfirmCommit(link.id)}
                          className="inline-flex items-center gap-1.5 rounded-md bg-accent px-2.5 py-1.5 text-xs font-medium text-white hover:bg-accent-hover disabled:opacity-60 cursor-pointer"
                        >
                          {commitBusyId === link.id ? (
                            <Loader2 className="h-3.5 w-3.5 animate-spin" />
                          ) : (
                            <Check className="h-3.5 w-3.5" />
                          )}
                          Confirmar
                        </button>
                        <button
                          type="button"
                          disabled={commitBusyId === link.id}
                          onClick={() => void handleDismissCommit(link.id)}
                          className="inline-flex items-center gap-1 rounded-md border border-border-subtle bg-surface px-2.5 py-1.5 text-xs font-medium text-text-primary hover:bg-app disabled:opacity-60 cursor-pointer"
                        >
                          <X className="h-3.5 w-3.5" />
                          Descartar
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
                <p className="text-xs text-text-secondary">Sin commits vinculados todavía.</p>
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
                          <p className="mt-0.5 font-mono text-[10px] text-text-secondary tabular-nums">
                            {link.commitSha.slice(0, 7)} · {link.branch} · score{' '}
                            {Number(link.matchScore).toFixed(3)}
                            {link.filesChanged !== null && ` · ${link.filesChanged} archivo(s)`}
                            {link.additions !== null && ` · +${link.additions}/-${link.deletions ?? 0}`}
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
                          <Avatar name={comment.authorName} src={comment.authorAvatarUrl} size="xs" />
                          <span className="text-xs font-medium text-text-primary">
                            {comment.authorName}
                          </span>
                        </div>
                        <span className="text-[11px] text-text-secondary">
                          {formatLocalDateTime(comment.createdAt)}
                        </span>
                      </div>
                      <div className="mt-2">
                        <RichMarkdown content={comment.content} className="text-xs" />
                      </div>
                    </div>
                  ))
                )}
              </div>

              <form onSubmit={handleAddComment} className="mt-3 space-y-2">
                <div className="flex items-center justify-between">
                  <span className="text-[11px] text-text-secondary">Soporta Markdown y embeds</span>
                  <div className="inline-flex rounded-md border border-border-subtle bg-app p-0.5 text-[11px]">
                    <button
                      type="button"
                      onClick={() => setCommentTab('write')}
                      className={`rounded px-2 py-0.5 font-medium cursor-pointer ${
                        commentTab === 'write' ? 'bg-surface text-text-primary' : 'text-text-secondary'
                      }`}
                    >
                      Escribir
                    </button>
                    <button
                      type="button"
                      onClick={() => setCommentTab('preview')}
                      className={`rounded px-2 py-0.5 font-medium cursor-pointer ${
                        commentTab === 'preview' ? 'bg-surface text-text-primary' : 'text-text-secondary'
                      }`}
                    >
                      Vista previa
                    </button>
                  </div>
                </div>
                {commentTab === 'write' ? (
                  <textarea
                    rows={3}
                    value={newComment}
                    onChange={(e) => setNewComment(e.target.value)}
                    placeholder="Escribe un comentario en Markdown…"
                    className="w-full rounded-md border border-border-subtle bg-app px-2.5 py-2 text-xs text-text-primary outline-none focus:border-accent"
                  />
                ) : (
                  <div className="min-h-[72px] rounded-md border border-border-subtle bg-app p-2.5">
                    {newComment.trim() ? (
                      <RichMarkdown content={newComment} className="text-xs" />
                    ) : (
                      <p className="text-[11px] italic text-text-secondary">Nada para previsualizar.</p>
                    )}
                  </div>
                )}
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

      {lightboxIndex !== null && imageAttachments.length > 0 && item && (
        <AttachmentLightbox
          images={imageAttachments}
          activeIndex={lightboxIndex}
          coverAttachmentId={item.coverAttachmentId}
          onClose={() => setLightboxIndex(null)}
          onChangeIndex={setLightboxIndex}
          onSetCover={(id) => void handleSetCover(id)}
          onDelete={(id) => void handleDeleteAttachment(id)}
        />
      )}
    </div>
  );
}
