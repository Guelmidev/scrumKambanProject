import { useCallback, useEffect, useRef, useState, type ClipboardEvent, type DragEvent, type FormEvent } from 'react';
import {
  Activity,
  AlertOctagon,
  AtSign,
  Check,
  CheckSquare,
  ChevronDown,
  ChevronRight,
  Download,
  ExternalLink,
  FileText,
  GitCommitHorizontal,
  Image as ImageIcon,
  Link2,
  Loader2,
  MessageSquare,
  Mic,
  Monitor,
  Paperclip,
  Pencil,
  Plus,
  RotateCcw,
  Square,
  StopCircle,
  Trash2,
  Upload,
  X,
} from 'lucide-react';
import { itemApi } from '../api/endpoints';
import { useAuth } from '../context/AuthContext';
import { useToast } from './ToastProvider';
import { Avatar } from './Avatar';
import { RichMarkdown } from './RichMarkdown';
import { AttachmentLightbox } from './AttachmentLightbox';
import { ActivityTimeline } from './ActivityTimeline';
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
  ActivityLogEntry,
  Attachment,
  BacklogItem,
  ItemStatus,
  ItemType,
  Priority,
  Project,
  TaskComment,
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
  const { user } = useAuth();
  const { showError, showSuccess } = useToast();
  const showStoryPoints = isStoryPointsEnabled(project.methodology);

  const [item, setItem] = useState<BacklogItem | null>(null);
  const [loading, setLoading] = useState(false);
  const [activeTab, setActiveTab] = useState<'details' | 'activity'>('details');
  const [advancedOpen, setAdvancedOpen] = useState(false);
  const [saveState, setSaveState] = useState<'idle' | 'saving' | 'saved'>('idle');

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
  const [mentionOpen, setMentionOpen] = useState(false);
  const [editingCommentId, setEditingCommentId] = useState<string | null>(null);
  const [editingCommentText, setEditingCommentText] = useState('');

  const [deleting, setDeleting] = useState(false);
  const [confirmingLinkId, setCommitBusyId] = useState<string | null>(null);

  // Dependencies & Activity timeline state
  const [projectItems, setProjectItems] = useState<BacklogItem[]>([]);
  const [selectedBlockerId, setSelectedBlockerId] = useState('');
  const [depBusy, setDepBusy] = useState(false);
  const [itemActivity, setItemActivity] = useState<ActivityLogEntry[]>([]);
  const [loadingActivity, setLoadingActivity] = useState(false);

  // Media / Attachments state
  const [uploading, setUploading] = useState(false);
  const [dragOverFiles, setDragOverFiles] = useState(false);
  const [lightboxIndex, setLightboxIndex] = useState<number | null>(null);
  const fileInputRef = useRef<HTMLInputElement>(null);

  // Recording state
  const [recordingMode, setRecordingMode] = useState<'audio' | 'screen' | null>(null);
  const recorderRef = useRef<MediaRecorder | null>(null);
  const streamRef = useRef<MediaStream | null>(null);
  const chunksRef = useRef<BlobPart[]>([]);

  // Ref for auto-save debounce & serialized PATCH queue
  const autoSaveTimerRef = useRef<number | null>(null);
  const pendingPatchRef = useRef<UpdateItemRequest>({});
  const saveQueueRef = useRef<Promise<void>>(Promise.resolve());
  const itemRef = useRef<BacklogItem | null>(null);
  itemRef.current = item;

  const hydrate = (data: BacklogItem) => {
    itemRef.current = data;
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

  const flushPendingSave = useCallback(() => {
    if (autoSaveTimerRef.current !== null) {
      window.clearTimeout(autoSaveTimerRef.current);
      autoSaveTimerRef.current = null;
    }
    const merged = pendingPatchRef.current;
    if (Object.keys(merged).length === 0) {
      return saveQueueRef.current;
    }
    const snapshotId = itemRef.current?.id;
    if (!snapshotId) {
      return saveQueueRef.current;
    }
    pendingPatchRef.current = {};
    setSaveState('saving');

    const run = saveQueueRef.current.then(async () => {
      const current = itemRef.current;
      if (!current || current.id !== snapshotId) return;
      try {
        const updated = await itemApi.updateItem(current.id, {
          ...merged,
          version: current.version,
        });
        itemRef.current = updated;
        setItem(updated);
        onItemChanged(updated);
        setSaveState('saved');
        window.setTimeout(() => setSaveState((s) => (s === 'saved' ? 'idle' : s)), 1800);
      } catch (err) {
        setSaveState('idle');
        showError(err, 'No se pudo guardar automáticamente.');
      }
    });
    saveQueueRef.current = run;
    return run;
  }, [onItemChanged, showError]);

  const persistPatch = useCallback(
    (patch: UpdateItemRequest) => {
      pendingPatchRef.current = { ...pendingPatchRef.current, ...patch };
      return flushPendingSave();
    },
    [flushPendingSave]
  );

  const scheduleAutoSave = useCallback(
    (patch: UpdateItemRequest) => {
      pendingPatchRef.current = { ...pendingPatchRef.current, ...patch };
      if (autoSaveTimerRef.current !== null) {
        window.clearTimeout(autoSaveTimerRef.current);
      }
      setSaveState('saving');
      autoSaveTimerRef.current = window.setTimeout(() => {
        autoSaveTimerRef.current = null;
        void flushPendingSave();
      }, 600);
    },
    [flushPendingSave]
  );

  const handleClose = useCallback(() => {
    void flushPendingSave();
    onClose();
  }, [flushPendingSave, onClose]);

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
    setActiveTab('details');
    setDescTab('write');
    setCommentTab('write');
    setSaveState('idle');
    setLightboxIndex(null);
    setEditingCommentId(null);
    setMentionOpen(false);
    setSelectedBlockerId('');
    setLoadingActivity(true);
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
    itemApi
      .listItems(project.id)
      .then((list) => {
        if (active) setProjectItems(list);
      })
      .catch(() => {});
    itemApi
      .listItemActivity(itemId, 20)
      .then((act) => {
        if (active) setItemActivity(act);
      })
      .catch(() => {
        if (active) setItemActivity([]);
      })
      .finally(() => {
        if (active) setLoadingActivity(false);
      });
    return () => {
      active = false;
      void flushPendingSave();
      if (streamRef.current) {
        streamRef.current.getTracks().forEach((t) => t.stop());
        streamRef.current = null;
      }
    };
  }, [itemId, onClose, showError, flushPendingSave]);

  if (!itemId) return null;

  const uploadFiles = async (files: File[]) => {
    const startItem = itemRef.current;
    if (!startItem || files.length === 0) return;
    setUploading(true);
    try {
      const uploadedList: Attachment[] = [];
      for (const file of files) {
        const uploaded = await itemApi.uploadAttachment(startItem.id, file);
        uploadedList.push(uploaded);
      }
      const latest = itemRef.current;
      if (!latest || latest.id !== startItem.id) return;
      const existingIds = new Set((latest.attachments ?? []).map((a) => a.id));
      const newOnes = uploadedList.reverse().filter((a) => !existingIds.has(a.id));
      const nextAttachments = [...newOnes, ...(latest.attachments ?? [])];
      const updated: BacklogItem = {
        ...latest,
        attachments: nextAttachments,
        attachmentCount: nextAttachments.length,
      };
      itemRef.current = updated;
      setItem(updated);
      onItemChanged(updated);
      setActiveTab('activity');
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
    if (files.length > 0) void uploadFiles(files);
  };

  const handlePaste = (e: ClipboardEvent<HTMLElement>) => {
    const files: File[] = [];
    for (const it of Array.from(e.clipboardData.items)) {
      if (it.kind === 'file') {
        const f = it.getAsFile();
        if (f) files.push(f);
      }
    }
    if (files.length > 0) void uploadFiles(files);
  };

  const handleDeleteAttachment = async (attachmentId: string) => {
    const startItem = itemRef.current;
    if (!startItem) return;
    try {
      await itemApi.deleteAttachment(attachmentId);
      const latest = itemRef.current;
      if (!latest || latest.id !== startItem.id) return;
      const nextAttachments = (latest.attachments ?? []).filter((a) => a.id !== attachmentId);
      const clearedCover = latest.coverAttachmentId === attachmentId;
      const updated: BacklogItem = {
        ...latest,
        attachments: nextAttachments,
        attachmentCount: nextAttachments.length,
        coverAttachmentId: clearedCover ? null : latest.coverAttachmentId,
        coverUrl: clearedCover ? null : latest.coverUrl,
      };
      itemRef.current = updated;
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
          const fname =
            mode === 'audio' ? `nota-voz-${Date.now()}.${ext}` : `clip-pantalla-${Date.now()}.${ext}`;
          void uploadFiles([new File([blob], fname, { type: finalMime.split(';')[0] })]);
        }
      };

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
    const next = [...keywords, tag];
    setKeywords(next);
    setKeywordInput('');
    void persistPatch({ keywords: next });
  };

  const handleRemoveKeyword = (tag: string) => {
    const next = keywords.filter((k) => k !== tag);
    setKeywords(next);
    void persistPatch({ keywords: next });
  };

  const handleAddChecklist = async (e: FormEvent) => {
    e.preventDefault();
    const startItem = itemRef.current;
    if (!startItem || !newCheckText.trim()) return;
    setAddingCheck(true);
    try {
      const created = await itemApi.addChecklistItem(startItem.id, { text: newCheckText.trim() });
      const latest = itemRef.current;
      if (!latest || latest.id !== startItem.id) return;
      const nextChecklist = [...latest.checklist, created];
      const updated: BacklogItem = {
        ...latest,
        checklist: nextChecklist,
        checklistTotal: nextChecklist.length,
        checklistCompleted: nextChecklist.filter((c) => c.isCompleted).length,
      };
      itemRef.current = updated;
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
    const startItem = itemRef.current;
    if (!startItem) return;
    try {
      const saved = await itemApi.updateChecklistItem(checkId, { isCompleted: !current });
      const latest = itemRef.current;
      if (!latest || latest.id !== startItem.id) return;
      const nextChecklist = latest.checklist.map((c) => (c.id === checkId ? saved : c));
      const updated: BacklogItem = {
        ...latest,
        checklist: nextChecklist,
        checklistTotal: nextChecklist.length,
        checklistCompleted: nextChecklist.filter((c) => c.isCompleted).length,
      };
      itemRef.current = updated;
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
      setMentionOpen(false);
    } catch (err) {
      showError(err, 'No se pudo enviar el comentario.');
    } finally {
      setAddingComment(false);
    }
  };

  const handleSaveCommentEdit = async (comment: TaskComment) => {
    const trimmed = editingCommentText.trim();
    if (!item || !trimmed) return;
    try {
      const saved = await itemApi.updateComment(comment.id, trimmed);
      const updated: BacklogItem = {
        ...item,
        comments: item.comments.map((c) => (c.id === saved.id ? saved : c)),
      };
      setItem(updated);
      onItemChanged(updated);
      setEditingCommentId(null);
      setEditingCommentText('');
    } catch (err) {
      showError(err, 'No se pudo editar el comentario.');
    }
  };

  const handleDeleteComment = async (commentId: string) => {
    if (!item) return;
    if (!window.confirm('¿Eliminar este comentario?')) return;
    try {
      await itemApi.deleteComment(commentId);
      const updated: BacklogItem = {
        ...item,
        comments: item.comments.filter((c) => c.id !== commentId),
      };
      setItem(updated);
      onItemChanged(updated);
    } catch (err) {
      showError(err, 'No se pudo eliminar el comentario.');
    }
  };

  const handleDelete = async () => {
    if (!item) return;
    if (!window.confirm(`¿Eliminar la tarea ${item.itemKey} («${item.title}»)?`)) return;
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

  const handleAddDependency = async () => {
    const startItem = itemRef.current;
    if (!startItem || !selectedBlockerId) return;
    setDepBusy(true);
    try {
      const updated = await itemApi.addDependency(startItem.id, selectedBlockerId);
      hydrate(updated);
      onItemChanged(updated);
      setSelectedBlockerId('');
      showSuccess('Dependencia añadida.');
      itemApi.listItemActivity(startItem.id, 20).then(setItemActivity).catch(() => {});
    } catch (err) {
      showError(err, 'No se pudo añadir la dependencia.');
    } finally {
      setDepBusy(false);
    }
  };

  const handleRemoveDependency = async (dependsOnId: string) => {
    const startItem = itemRef.current;
    if (!startItem) return;
    setDepBusy(true);
    try {
      const updated = await itemApi.removeDependency(startItem.id, dependsOnId);
      hydrate(updated);
      onItemChanged(updated);
      showSuccess('Dependencia eliminada.');
      itemApi.listItemActivity(startItem.id, 20).then(setItemActivity).catch(() => {});
    } catch (err) {
      showError(err, 'No se pudo eliminar la dependencia.');
    } finally {
      setDepBusy(false);
    }
  };

  const insertMention = (handle: string) => {
    setNewComment((prev) => `${prev}${prev && !prev.endsWith(' ') ? ' ' : ''}@${handle} `);
    setMentionOpen(false);
  };

  const suggestedCommits = (item?.commitLinks ?? []).filter((l) => l.status === 'SUGGESTED');
  const linkedCommits = (item?.commitLinks ?? []).filter((l) => l.status === 'LINKED');
  const attachments: Attachment[] = item?.attachments ?? [];
  const imageAttachments = attachments.filter((a) => a.isImage);
  const fileAttachments = attachments.filter((a) => !a.isImage);
  const activityCount = (item?.comments.length ?? 0) + attachments.length + suggestedCommits.length + linkedCommits.length;
  const canModerate = project.myRole === 'OWNER' || project.myRole === 'PO' || project.myRole === 'SM';

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-label="Detalle de tarea"
      className="fixed inset-0 z-40 flex justify-end bg-black/35 backdrop-blur-[1px]"
      onClick={handleClose}
    >
      <aside
        className="ao-popover flex h-full w-full max-w-xl flex-col border-l border-border-subtle bg-surface"
        onClick={(e) => e.stopPropagation()}
        onPaste={handlePaste}
      >
        {/* Header con estado de autoguardado */}
        <div className="flex items-center justify-between border-b border-border-subtle px-5 py-3">
          <div className="flex items-center gap-2.5 min-w-0">
            <span className="font-mono text-xs font-semibold text-text-secondary">
              {item?.itemKey ?? '…'}
            </span>
            {item && (
              <span className="rounded border border-border-subtle bg-app px-2 py-0.5 text-[11px] font-medium text-text-primary">
                {STATUS_LABELS[item.status]}
              </span>
            )}
            {saveState === 'saving' && (
              <span className="inline-flex items-center gap-1 text-[11px] text-text-secondary">
                <Loader2 className="h-3 w-3 animate-spin" />
                Guardando…
              </span>
            )}
            {saveState === 'saved' && (
              <span className="inline-flex items-center gap-1 text-[11px] text-emerald-600 dark:text-emerald-400">
                <Check className="h-3 w-3" />
                Guardado
              </span>
            )}
          </div>
          <div className="flex items-center gap-1.5">
            {item && (
              <button
                type="button"
                onClick={() => void handleDelete()}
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
              onClick={handleClose}
              aria-label="Cerrar panel"
              className="inline-flex h-8 w-8 items-center justify-center rounded-md text-text-secondary transition-colors hover:bg-app hover:text-text-primary cursor-pointer"
            >
              <X className="h-4 w-4" />
            </button>
          </div>
        </div>

        {/* Pestañas limpias */}
        {item && (
          <div className="flex items-center gap-1 border-b border-border-subtle bg-app/40 px-5">
            <button
              type="button"
              onClick={() => setActiveTab('details')}
              className={`border-b-2 px-3 py-2.5 text-xs font-medium transition-colors cursor-pointer ${
                activeTab === 'details'
                  ? 'border-accent text-accent'
                  : 'border-transparent text-text-secondary hover:text-text-primary'
              }`}
            >
              Detalles
            </button>
            <button
              type="button"
              onClick={() => setActiveTab('activity')}
              className={`inline-flex items-center gap-1.5 border-b-2 px-3 py-2.5 text-xs font-medium transition-colors cursor-pointer ${
                activeTab === 'activity'
                  ? 'border-accent text-accent'
                  : 'border-transparent text-text-secondary hover:text-text-primary'
              }`}
            >
              Actividad y media
              {activityCount > 0 && (
                <span className="rounded-full bg-app px-1.5 py-0.5 text-[10px] font-semibold tabular-nums text-text-secondary">
                  {activityCount}
                </span>
              )}
            </button>
          </div>
        )}

        {loading || !item ? (
          <div className="flex flex-1 items-center justify-center text-sm text-text-secondary">
            <Loader2 className="mr-2 h-4 w-4 animate-spin text-accent" />
            Cargando detalle…
          </div>
        ) : activeTab === 'details' ? (
          /* TAB 1: DETALLES (limpio, con autoguardado) */
          <div className="flex-1 overflow-y-auto px-5 py-4 space-y-5">
            {item.coverUrl && (
              <div className="relative h-32 w-full overflow-hidden rounded-lg border border-border-subtle bg-app">
                <img src={item.coverUrl} alt={`Portada de ${item.itemKey}`} className="h-full w-full object-cover" />
                <button
                  type="button"
                  onClick={() => void handleSetCover(null)}
                  className="absolute right-2 top-2 rounded-md bg-black/60 px-2 py-1 text-[11px] font-medium text-white hover:bg-black/80 cursor-pointer"
                >
                  Quitar portada
                </button>
              </div>
            )}

            {item.status === 'IN_REVIEW' && (
              <div className="ao-badge-info flex flex-wrap items-center justify-between gap-3 rounded-lg border p-3">
                <p className="text-xs font-medium">Pendiente de revisión.</p>
                <div className="flex items-center gap-2">
                  <button
                    type="button"
                    onClick={() => void handleReviewAction('IN_PROGRESS')}
                    className="inline-flex items-center gap-1 rounded-md border border-border-subtle bg-surface px-2.5 py-1 text-xs font-medium text-text-primary hover:bg-app cursor-pointer"
                  >
                    <RotateCcw className="h-3.5 w-3.5" />
                    Pedir cambios
                  </button>
                  <button
                    type="button"
                    onClick={() => void handleReviewAction('DONE')}
                    className="inline-flex items-center gap-1 rounded-md bg-accent px-2.5 py-1 text-xs font-medium text-white hover:bg-accent-hover cursor-pointer"
                  >
                    <Check className="h-3.5 w-3.5" />
                    Aprobar
                  </button>
                </div>
              </div>
            )}

            {/* Título editable con autoguardado */}
            <input
              type="text"
              value={title}
              onChange={(e) => {
                const v = e.target.value;
                setTitle(v);
                if (v.trim()) scheduleAutoSave({ title: v.trim() });
              }}
              aria-label="Título de la tarea"
              className="w-full rounded-md border border-transparent bg-transparent px-1 py-1 text-base font-semibold text-text-primary outline-none transition-colors hover:bg-app focus:border-accent focus:bg-app"
            />

            {/* Grid compacto de campos clave */}
            <div className="grid grid-cols-2 gap-3 sm:grid-cols-4 rounded-lg border border-border-subtle bg-app/50 p-3">
              <div>
                <label className="block text-[10px] font-semibold uppercase tracking-wider text-text-secondary">
                  Responsable
                </label>
                <select
                  value={assigneeId}
                  onChange={(e) => {
                    const v = e.target.value;
                    setAssigneeId(v);
                    void persistPatch(v ? { assigneeId: v } : { unassign: true });
                  }}
                  className="mt-1 w-full rounded border border-border-subtle bg-surface px-2 py-1 text-xs text-text-primary outline-none focus:border-accent cursor-pointer"
                >
                  <option value="">Sin asignar</option>
                  {members.map((m) => (
                    <option key={m.userId} value={m.userId}>
                      {m.name}
                    </option>
                  ))}
                </select>
              </div>

              <div>
                <label className="block text-[10px] font-semibold uppercase tracking-wider text-text-secondary">
                  Tipo
                </label>
                <select
                  value={type}
                  onChange={(e) => {
                    const v = e.target.value as ItemType;
                    setType(v);
                    void persistPatch({ type: v });
                  }}
                  className="mt-1 w-full rounded border border-border-subtle bg-surface px-2 py-1 text-xs text-text-primary outline-none focus:border-accent cursor-pointer"
                >
                  {ITEM_TYPES.map((t) => (
                    <option key={t} value={t}>
                      {TYPE_LABELS[t]}
                    </option>
                  ))}
                </select>
              </div>

              <div>
                <label className="block text-[10px] font-semibold uppercase tracking-wider text-text-secondary">
                  Prioridad
                </label>
                <select
                  value={priority}
                  onChange={(e) => {
                    const v = e.target.value as Priority;
                    setPriority(v);
                    void persistPatch({ priority: v });
                  }}
                  className="mt-1 w-full rounded border border-border-subtle bg-surface px-2 py-1 text-xs text-text-primary outline-none focus:border-accent cursor-pointer"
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
                  <label className="block text-[10px] font-semibold uppercase tracking-wider text-text-secondary">
                    Puntos
                  </label>
                  <select
                    value={storyPoints}
                    onChange={(e) => {
                      const v = e.target.value;
                      setStoryPoints(v);
                      if (v) void persistPatch({ storyPoints: Number(v) });
                    }}
                    className="mt-1 w-full rounded border border-border-subtle bg-surface px-2 py-1 text-xs tabular-nums text-text-primary outline-none focus:border-accent cursor-pointer"
                  >
                    <option value="">—</option>
                    {FIBONACCI_POINTS.map((pt) => (
                      <option key={pt} value={pt}>
                        {pt}
                      </option>
                    ))}
                  </select>
                </div>
              )}
            </div>

            {/* Descripción Markdown */}
            <div>
              <div className="flex items-center justify-between">
                <span className="text-xs font-medium text-text-secondary">Descripción</span>
                <div className="inline-flex rounded-md border border-border-subtle bg-app p-0.5 text-[11px]">
                  <button
                    type="button"
                    onClick={() => setDescTab('write')}
                    className={`rounded px-2 py-0.5 font-medium cursor-pointer ${
                      descTab === 'write' ? 'bg-surface text-text-primary' : 'text-text-secondary'
                    }`}
                  >
                    Escribir
                  </button>
                  <button
                    type="button"
                    onClick={() => setDescTab('preview')}
                    className={`rounded px-2 py-0.5 font-medium cursor-pointer ${
                      descTab === 'preview' ? 'bg-surface text-text-primary' : 'text-text-secondary'
                    }`}
                  >
                    Vista previa
                  </button>
                </div>
              </div>
              {descTab === 'write' ? (
                <textarea
                  rows={5}
                  value={description}
                  onChange={(e) => {
                    const v = e.target.value;
                    setDescription(v);
                    scheduleAutoSave({ description: v });
                  }}
                  placeholder="Contexto o criterios de aceptación en Markdown… (Ctrl+V para pegar capturas)"
                  className="mt-1.5 w-full rounded-md border border-border-subtle bg-app px-3 py-2 text-sm text-text-primary outline-none focus:border-accent"
                />
              ) : (
                <div className="mt-1.5 min-h-[120px] rounded-md border border-border-subtle bg-app p-3">
                  {description.trim() ? (
                    <RichMarkdown content={description} />
                  ) : (
                    <p className="text-xs italic text-text-secondary">Sin descripción.</p>
                  )}
                </div>
              )}
            </div>

            {/* Bloqueo */}
            <div
              className={`rounded-lg border p-3 ${
                isBlocked ? 'ao-badge-danger' : 'border-border-subtle bg-app/40'
              }`}
            >
              <label className="flex cursor-pointer items-center gap-2 text-xs font-medium text-text-primary">
                <input
                  type="checkbox"
                  checked={isBlocked}
                  onChange={(e) => {
                    const next = e.target.checked;
                    setIsBlocked(next);
                    void persistPatch({ isBlocked: next, blockReason: next ? blockReason.trim() : '' });
                  }}
                  className="h-4 w-4 accent-red-600"
                />
                <AlertOctagon className="h-3.5 w-3.5 text-red-600 dark:text-red-400" />
                Marcar como bloqueada
              </label>
              {isBlocked && (
                <input
                  type="text"
                  value={blockReason}
                  onChange={(e) => {
                    const v = e.target.value;
                    setBlockReason(v);
                    scheduleAutoSave({ isBlocked: true, blockReason: v.trim() });
                  }}
                  placeholder="Motivo del bloqueo…"
                  className="mt-2 w-full rounded-md border border-red-200 bg-surface px-2.5 py-1.5 text-xs text-text-primary outline-none focus:border-red-500 dark:border-red-900/70"
                />
              )}
            </div>

            {/* Checklist */}
            <section className="border-t border-border-subtle pt-4">
              <div className="flex items-center justify-between">
                <h3 className="flex items-center gap-2 text-xs font-semibold uppercase tracking-wide text-text-primary">
                  <CheckSquare className="h-4 w-4 text-text-secondary" />
                  Checklist
                </h3>
                <span className="text-xs text-text-secondary tabular-nums">
                  {item.checklistCompleted}/{item.checklistTotal}
                </span>
              </div>

              <div className="mt-2.5 space-y-1">
                {item.checklist.map((check) => (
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
                    <span className={check.isCompleted ? 'text-text-secondary line-through' : 'text-text-primary'}>
                      {check.text}
                    </span>
                  </button>
                ))}
              </div>

              <form onSubmit={handleAddChecklist} className="mt-2.5 flex gap-2">
                <input
                  type="text"
                  value={newCheckText}
                  onChange={(e) => setNewCheckText(e.target.value)}
                  placeholder="Añadir subtarea…"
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

            {/* Dependencias entre tareas */}
            <section className="border-t border-border-subtle pt-4 space-y-2.5">
              <div className="flex items-center justify-between">
                <h3 className="flex items-center gap-2 text-xs font-semibold uppercase tracking-wide text-text-primary">
                  <Link2 className="h-4 w-4 text-text-secondary" />
                  Dependencias
                </h3>
                {(item.openBlockerCount ?? 0) > 0 && (
                  <span className="ao-badge-warn rounded border px-1.5 py-0.5 text-[10px] font-medium tabular-nums">
                    {item.openBlockerCount} abierta{item.openBlockerCount === 1 ? '' : 's'}
                  </span>
                )}
              </div>

              {(item.blockedBy ?? []).length > 0 && (
                <div className="space-y-1">
                  <p className="text-[10px] font-medium uppercase tracking-wider text-text-secondary">
                    Bloqueada por
                  </p>
                  {(item.blockedBy ?? []).map((dep) => (
                    <div
                      key={dep.id}
                      className="flex items-center justify-between gap-2 rounded-md border border-border-subtle bg-app px-2.5 py-1.5 text-xs"
                    >
                      <span className="flex min-w-0 items-center gap-2">
                        <span className="shrink-0 font-mono text-[10px] text-text-secondary">
                          {dep.itemKey}
                        </span>
                        <span className={`truncate ${dep.status === 'DONE' ? 'line-through text-text-secondary' : 'text-text-primary'}`}>
                          {dep.title}
                        </span>
                      </span>
                      <div className="flex shrink-0 items-center gap-1.5">
                        <span className="rounded border border-border-subtle bg-surface px-1.5 py-0.5 text-[10px] text-text-secondary">
                          {STATUS_LABELS[dep.status]}
                        </span>
                        <button
                          type="button"
                          disabled={depBusy}
                          onClick={() => void handleRemoveDependency(dep.id)}
                          aria-label={`Quitar dependencia ${dep.itemKey}`}
                          className="rounded p-0.5 text-text-secondary hover:text-red-500 cursor-pointer disabled:opacity-50"
                        >
                          <X className="h-3 w-3" />
                        </button>
                      </div>
                    </div>
                  ))}
                </div>
              )}

              {(item.blocks ?? []).length > 0 && (
                <div className="space-y-1">
                  <p className="text-[10px] font-medium uppercase tracking-wider text-text-secondary">
                    Bloquea a
                  </p>
                  <div className="flex flex-wrap gap-1.5">
                    {(item.blocks ?? []).map((dep) => (
                      <span
                        key={dep.id}
                        className="inline-flex items-center gap-1 rounded border border-border-subtle bg-app px-2 py-0.5 text-[11px] text-text-primary"
                      >
                        <span className="font-mono text-[10px] text-text-secondary">{dep.itemKey}</span>
                        <span className="max-w-[140px] truncate">{dep.title}</span>
                      </span>
                    ))}
                  </div>
                </div>
              )}

              <div className="flex gap-2">
                <select
                  value={selectedBlockerId}
                  onChange={(e) => setSelectedBlockerId(e.target.value)}
                  aria-label="Seleccionar tarea bloqueante"
                  className="min-w-0 flex-1 rounded-md border border-border-subtle bg-app px-2.5 py-1.5 text-xs text-text-primary outline-none focus:border-accent cursor-pointer"
                >
                  <option value="">Añadir dependencia («bloqueada por»…)</option>
                  {projectItems
                    .filter(
                      (candidate) =>
                        candidate.id !== item.id &&
                        !(item.blockedBy ?? []).some((b) => b.id === candidate.id)
                    )
                    .map((candidate) => (
                      <option key={candidate.id} value={candidate.id}>
                        {candidate.itemKey} · {candidate.title}
                      </option>
                    ))}
                </select>
                <button
                  type="button"
                  disabled={depBusy || !selectedBlockerId}
                  onClick={() => void handleAddDependency()}
                  className="inline-flex shrink-0 items-center gap-1 rounded-md border border-border-subtle bg-surface px-2.5 py-1.5 text-xs font-medium text-text-primary hover:border-accent hover:text-accent disabled:opacity-50 cursor-pointer"
                >
                  <Plus className="h-3.5 w-3.5" />
                  Vincular
                </button>
              </div>
            </section>

            {/* Sección avanzada plegable (fechas y palabras clave) */}
            <section className="border-t border-border-subtle pt-3">
              <button
                type="button"
                onClick={() => setAdvancedOpen((p) => !p)}
                className="flex w-full items-center justify-between text-xs font-medium text-text-secondary hover:text-text-primary cursor-pointer"
              >
                <span className="inline-flex items-center gap-1.5">
                  {advancedOpen ? <ChevronDown className="h-3.5 w-3.5" /> : <ChevronRight className="h-3.5 w-3.5" />}
                  Fechas y palabras clave (GitHub)
                </span>
                {keywords.length > 0 && (
                  <span className="text-[11px] tabular-nums">{keywords.length} tags</span>
                )}
              </button>

              {advancedOpen && (
                <div className="mt-3 space-y-4">
                  <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                    <div>
                      <label className="block text-xs font-medium text-text-secondary">Inicio programado</label>
                      <input
                        type="datetime-local"
                        value={scheduledStart}
                        onChange={(e) => {
                          const v = e.target.value;
                          setScheduledStart(v);
                          if (v) void persistPatch({ scheduledStart: new Date(v).toISOString() });
                        }}
                        className="mt-1 w-full rounded-md border border-border-subtle bg-app px-2.5 py-1.5 text-xs text-text-primary outline-none focus:border-accent"
                      />
                    </div>
                    <div>
                      <label className="block text-xs font-medium text-text-secondary">Fin programado</label>
                      <input
                        type="datetime-local"
                        value={scheduledEnd}
                        onChange={(e) => {
                          const v = e.target.value;
                          setScheduledEnd(v);
                          if (v) void persistPatch({ scheduledEnd: new Date(v).toISOString() });
                        }}
                        className="mt-1 w-full rounded-md border border-border-subtle bg-app px-2.5 py-1.5 text-xs text-text-primary outline-none focus:border-accent"
                      />
                    </div>
                  </div>

                  <div>
                    <label className="block text-xs font-medium text-text-secondary">Palabras clave</label>
                    <div className="mt-1 flex gap-2">
                      <input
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
                              onClick={() => handleRemoveKeyword(tag)}
                              className="text-text-secondary hover:text-text-primary cursor-pointer"
                            >
                              <X className="h-3 w-3" />
                            </button>
                          </span>
                        ))}
                      </div>
                    )}
                  </div>
                </div>
              )}
            </section>
          </div>
        ) : (
          /* TAB 2: ACTIVIDAD Y MEDIA (Comentarios con @menciones/editar/borrar, Adjuntos, GitHub) */
          <div className="flex-1 overflow-y-auto px-5 py-4 space-y-6">
            {/* Adjuntos & Media */}
            <section
              className="space-y-3"
              onDragOver={(e) => {
                e.preventDefault();
                setDragOverFiles(true);
              }}
              onDragLeave={(e) => {
                if (!e.currentTarget.contains(e.relatedTarget as Node)) setDragOverFiles(false);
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
                    className={`inline-flex items-center gap-1 rounded-md border px-2 py-1 text-[11px] font-medium cursor-pointer ${
                      recordingMode === 'audio' ? 'ao-badge-danger' : 'border-border-subtle bg-app text-text-primary hover:border-accent'
                    }`}
                  >
                    {recordingMode === 'audio' ? <><StopCircle className="h-3 w-3" /> Detener</> : <><Mic className="h-3 w-3" /> Voz</>}
                  </button>
                  <button
                    type="button"
                    onClick={() => void startRecording('screen')}
                    className={`inline-flex items-center gap-1 rounded-md border px-2 py-1 text-[11px] font-medium cursor-pointer ${
                      recordingMode === 'screen' ? 'ao-badge-danger' : 'border-border-subtle bg-app text-text-primary hover:border-accent'
                    }`}
                  >
                    {recordingMode === 'screen' ? <><StopCircle className="h-3 w-3" /> Detener</> : <><Monitor className="h-3 w-3" /> Pantalla</>}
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
                className={`flex cursor-pointer items-center justify-center rounded-lg border border-dashed px-4 py-2.5 text-xs transition-colors ${
                  dragOverFiles
                    ? 'border-accent bg-accent/10 text-accent'
                    : 'border-border-subtle bg-app/50 text-text-secondary hover:border-accent/60'
                }`}
              >
                Arrastra archivos, haz clic o pulsa <span className="mx-1 font-mono font-semibold">Ctrl+V</span> para capturas.
              </div>

              {imageAttachments.length > 0 && (
                <div className="grid grid-cols-3 gap-2">
                  {imageAttachments.map((img, idx) => {
                    const isCover = item.coverAttachmentId === img.id;
                    return (
                      <div key={img.id} className="group relative overflow-hidden rounded-lg border border-border-subtle bg-app">
                        <button type="button" onClick={() => setLightboxIndex(idx)} className="block h-20 w-full cursor-zoom-in">
                          <img src={img.downloadUrl} alt={img.originalFilename} loading="lazy" className="h-full w-full object-cover" />
                        </button>
                        <div className="flex items-center justify-between gap-1 px-1.5 py-1 text-[10px] bg-surface border-t border-border-subtle">
                          <button
                            type="button"
                            onClick={() => void handleSetCover(isCover ? null : img.id)}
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
                          >
                            <Trash2 className="h-2.5 w-2.5" />
                          </button>
                        </div>
                      </div>
                    );
                  })}
                </div>
              )}

              {fileAttachments.map((att) => (
                <div key={att.id} className="rounded-lg border border-border-subtle bg-app p-2.5 space-y-2">
                  <div className="flex items-center justify-between gap-2">
                    <div className="flex min-w-0 items-center gap-2">
                      <FileText className="h-4 w-4 shrink-0 text-text-secondary" />
                      <div className="min-w-0">
                        <p className="truncate text-xs font-medium text-text-primary">{att.originalFilename}</p>
                        <p className="text-[10px] text-text-secondary tabular-nums">{formatBytes(att.sizeBytes)}</p>
                      </div>
                    </div>
                    <div className="flex items-center gap-1">
                      <a href={att.downloadUrl} download={att.originalFilename} className="rounded p-1 text-text-secondary hover:text-accent">
                        <Download className="h-3.5 w-3.5" />
                      </a>
                      <button type="button" onClick={() => void handleDeleteAttachment(att.id)} className="rounded p-1 text-text-secondary hover:text-red-500 cursor-pointer">
                        <Trash2 className="h-3.5 w-3.5" />
                      </button>
                    </div>
                  </div>
                  {att.mimeType.startsWith('audio/') && <audio controls preload="metadata" src={att.downloadUrl} className="w-full h-8" />}
                  {att.mimeType.startsWith('video/') && <video controls preload="metadata" src={att.downloadUrl} className="w-full max-h-48 rounded bg-black" />}
                </div>
              ))}
            </section>

            {/* GitHub commits */}
            {(suggestedCommits.length > 0 || linkedCommits.length > 0) && (
              <section className="border-t border-border-subtle pt-4 space-y-2.5">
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
                      className="inline-flex items-center gap-1 rounded border border-border-subtle bg-app px-2 py-0.5 text-[11px] font-medium hover:border-accent hover:text-accent"
                    >
                      Ver código <ExternalLink className="h-3 w-3" />
                    </a>
                  )}
                </div>

                {suggestedCommits.map((link) => (
                  <div key={link.id} className="ao-badge-warn rounded-lg border p-3 text-xs">
                    <p className="text-[10px] font-semibold uppercase tabular-nums">
                      Sugerido · score {Number(link.matchScore).toFixed(3)}
                    </p>
                    <p className="mt-1 font-medium text-text-primary">{link.commitMessage}</p>
                    <div className="mt-2 flex flex-wrap gap-2">
                      <button
                        type="button"
                        disabled={confirmingLinkId === link.id}
                        onClick={() => void handleConfirmCommit(link.id)}
                        className="inline-flex items-center gap-1 rounded bg-accent px-2.5 py-1 text-[11px] font-medium text-white cursor-pointer"
                      >
                        <Check className="h-3 w-3" /> Confirmar
                      </button>
                      <button
                        type="button"
                        disabled={confirmingLinkId === link.id}
                        onClick={() => void handleDismissCommit(link.id)}
                        className="inline-flex items-center gap-1 rounded border border-border-subtle bg-surface px-2.5 py-1 text-[11px] text-text-primary cursor-pointer"
                      >
                        <X className="h-3 w-3" /> Descartar
                      </button>
                    </div>
                  </div>
                ))}

                {linkedCommits.map((link) => (
                  <div key={link.id} className="flex items-start justify-between gap-3 rounded-md border border-border-subtle bg-app p-2.5 text-xs">
                    <div className="min-w-0">
                      <p className="font-medium text-text-primary break-words">{link.commitMessage}</p>
                      <p className="mt-0.5 font-mono text-[10px] text-text-secondary tabular-nums">
                        {link.commitSha.slice(0, 7)} · {link.branch}
                        {link.filesChanged !== null && ` · ${link.filesChanged} archivo(s)`}
                      </p>
                    </div>
                    <a
                      href={link.compareUrl || link.commitUrl}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="shrink-0 rounded border border-border-subtle bg-surface px-2 py-1 text-[11px] hover:border-accent"
                    >
                      Diff ↗
                    </a>
                  </div>
                ))}
              </section>
            )}

            {/* Comentarios con @menciones, editar y borrar */}
            <section className="border-t border-border-subtle pt-4 space-y-3">
              <h3 className="flex items-center gap-2 text-xs font-semibold uppercase tracking-wide text-text-primary">
                <MessageSquare className="h-4 w-4 text-text-secondary" />
                Comentarios ({item.comments.length})
              </h3>

              <div className="space-y-2.5">
                {item.comments.length === 0 ? (
                  <p className="text-xs text-text-secondary">Sin comentarios todavía.</p>
                ) : (
                  item.comments.map((comment) => {
                    const isMine = user?.id === comment.authorId;
                    const canDelete = isMine || canModerate;
                    const isEditing = editingCommentId === comment.id;
                    return (
                      <div key={comment.id} className="group rounded-md border border-border-subtle bg-app p-3">
                        <div className="flex items-center justify-between gap-2">
                          <div className="flex items-center gap-2">
                            <Avatar name={comment.authorName} src={comment.authorAvatarUrl} size="xs" />
                            <span className="text-xs font-medium text-text-primary">{comment.authorName}</span>
                            {comment.updatedAt && (
                              <span className="text-[10px] italic text-text-secondary">(editado)</span>
                            )}
                          </div>
                          <div className="flex items-center gap-1.5">
                            <span className="text-[10px] text-text-secondary">{formatLocalDateTime(comment.createdAt)}</span>
                            {isMine && !isEditing && (
                              <button
                                type="button"
                                onClick={() => {
                                  setEditingCommentId(comment.id);
                                  setEditingCommentText(comment.content);
                                }}
                                title="Editar comentario"
                                className="opacity-100 sm:opacity-0 sm:group-hover:opacity-100 focus:opacity-100 rounded p-0.5 text-text-secondary hover:text-accent cursor-pointer"
                              >
                                <Pencil className="h-3 w-3" />
                              </button>
                            )}
                            {canDelete && !isEditing && (
                              <button
                                type="button"
                                onClick={() => void handleDeleteComment(comment.id)}
                                title="Eliminar comentario"
                                className="opacity-100 sm:opacity-0 sm:group-hover:opacity-100 focus:opacity-100 rounded p-0.5 text-text-secondary hover:text-red-500 cursor-pointer"
                              >
                                <Trash2 className="h-3 w-3" />
                              </button>
                            )}
                          </div>
                        </div>

                        {isEditing ? (
                          <div className="mt-2 space-y-2">
                            <textarea
                              rows={2}
                              value={editingCommentText}
                              onChange={(e) => setEditingCommentText(e.target.value)}
                              className="w-full rounded border border-accent bg-surface px-2 py-1.5 text-xs text-text-primary outline-none"
                            />
                            <div className="flex justify-end gap-1.5">
                              <button
                                type="button"
                                onClick={() => setEditingCommentId(null)}
                                className="rounded border border-border-subtle px-2 py-1 text-[11px] text-text-secondary cursor-pointer"
                              >
                                Cancelar
                              </button>
                              <button
                                type="button"
                                onClick={() => void handleSaveCommentEdit(comment)}
                                className="rounded bg-accent px-2.5 py-1 text-[11px] font-medium text-white cursor-pointer"
                              >
                                Guardar
                              </button>
                            </div>
                          </div>
                        ) : (
                          <div className="mt-2">
                            <RichMarkdown content={comment.content} className="text-xs" />
                          </div>
                        )}
                      </div>
                    );
                  })
                )}
              </div>

              <form onSubmit={handleAddComment} className="relative space-y-2">
                {mentionOpen && members.length > 0 && (
                  <div className="ao-popover absolute bottom-28 left-0 z-20 w-60 rounded-lg border border-border-subtle bg-surface-elevated p-1.5">
                    <p className="px-2 py-1 text-[10px] font-semibold uppercase tracking-wider text-text-secondary">
                      Mencionar a…
                    </p>
                    {members.map((m) => {
                      const handle = m.githubUsername || m.name.trim().split(/\s+/)[0];
                      return (
                        <button
                          key={m.userId}
                          type="button"
                          onClick={() => insertMention(handle)}
                          className="flex w-full items-center gap-2 rounded-md px-2 py-1.5 text-left text-xs hover:bg-app cursor-pointer"
                        >
                          <Avatar name={m.name} src={m.avatarUrl} size="xs" />
                          <span className="truncate font-medium">{m.name}</span>
                          <span className="ml-auto font-mono text-[10px] text-text-secondary">@{handle}</span>
                        </button>
                      );
                    })}
                  </div>
                )}

                <div className="flex items-center justify-between">
                  <button
                    type="button"
                    onClick={() => setMentionOpen((p) => !p)}
                    className="inline-flex items-center gap-1 rounded border border-border-subtle bg-app px-2 py-0.5 text-[11px] text-text-secondary hover:border-accent hover:text-accent cursor-pointer"
                  >
                    <AtSign className="h-3 w-3" /> Mencionar
                  </button>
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
                    placeholder="Escribe un comentario… usa @nombre para notificar"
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

            {/* Historial de actividad (AuditLog) */}
            <section className="border-t border-border-subtle pt-4 space-y-3">
              <h3 className="flex items-center gap-2 text-xs font-semibold uppercase tracking-wide text-text-primary">
                <Activity className="h-4 w-4 text-text-secondary" />
                Historial de actividad
              </h3>
              <ActivityTimeline
                entries={itemActivity}
                loading={loadingActivity}
                showItemLink={false}
                emptyText="Sin cambios registrados aún."
              />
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
