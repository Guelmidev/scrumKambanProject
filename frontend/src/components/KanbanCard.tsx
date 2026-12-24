import { useState } from 'react';
import {
  AlertOctagon,
  Check,
  CheckSquare,
  Clock,
  ExternalLink,
  GitCommitHorizontal,
  Link2,
  Paperclip,
  X,
} from 'lucide-react';
import { Avatar } from './Avatar';
import { useI18n } from '../i18n/I18nContext';
import { getTypeLabel } from '../utils/methodology';
import type { BacklogItem, ItemType } from '../types/api';

interface KanbanCardProps {
  item: BacklogItem;
  showStoryPoints: boolean;
  compact?: boolean;
  isDragging?: boolean;
  onOpen: (itemId: string) => void;
  onConfirmCommit?: (item: BacklogItem, linkId: string) => Promise<void>;
  onDismissCommit?: (item: BacklogItem, linkId: string) => Promise<void>;
  onDragStart: (item: BacklogItem) => void;
  onDragEnd: () => void;
}

const TYPE_BADGE_CLASSES: Record<ItemType, string> = {
  STORY: 'ao-badge-info',
  BUG: 'ao-badge-warn',
  TASK: 'border-border-subtle bg-app text-text-secondary',
};

function getAgeDays(item: BacklogItem): number | null {
  if (item.status !== 'IN_PROGRESS' && item.status !== 'IN_REVIEW') return null;
  const ref = item.statusChangedAt ?? item.startedAt ?? item.createdAt;
  if (!ref) return null;
  const diffMs = Date.now() - new Date(ref).getTime();
  const days = Math.floor(diffMs / (1000 * 60 * 60 * 24));
  return days >= 3 ? days : null;
}

export function KanbanCard({
  item,
  showStoryPoints,
  compact = true,
  isDragging = false,
  onOpen,
  onConfirmCommit,
  onDismissCommit,
  onDragStart,
  onDragEnd,
}: KanbanCardProps) {
  const { t } = useI18n();
  const [commitBusy, setCommitBusy] = useState(false);
  const ageDays = getAgeDays(item);
  const isCritical = !item.isBlocked && item.priority === 'CRITICAL';
  const isHigh = !item.isBlocked && item.priority === 'HIGH';

  const leftBorderClass = item.isBlocked
    ? 'border-l-[3px] border-l-rose-400/80'
    : isCritical
      ? 'border-l-[3px] border-l-amber-500'
      : isHigh
        ? 'border-l-[3px] border-l-accent/70'
        : '';

  const suggestedLinkId =
    item.latestSuggestedCommitLinkId ??
    item.commitLinks?.find((c) => c.status === 'SUGGESTED')?.id ??
    null;

  const handleConfirm = async (e: React.MouseEvent) => {
    e.stopPropagation();
    if (!suggestedLinkId || !onConfirmCommit || commitBusy) return;
    setCommitBusy(true);
    try {
      await onConfirmCommit(item, suggestedLinkId);
    } finally {
      setCommitBusy(false);
    }
  };

  const handleDismiss = async (e: React.MouseEvent) => {
    e.stopPropagation();
    if (!suggestedLinkId || !onDismissCommit || commitBusy) return;
    setCommitBusy(true);
    try {
      await onDismissCommit(item, suggestedLinkId);
    } finally {
      setCommitBusy(false);
    }
  };

  return (
    <div
      draggable
      onDragStart={(e) => {
        e.dataTransfer.effectAllowed = 'move';
        e.dataTransfer.setData('text/plain', item.id);
        onDragStart(item);
      }}
      onDragEnd={onDragEnd}
      onClick={() => onOpen(item.id)}
      role="button"
      tabIndex={0}
      onKeyDown={(e) => {
        if (e.key === 'Enter' || e.key === ' ') {
          e.preventDefault();
          onOpen(item.id);
        }
      }}
      className={`ao-card-hover group cursor-grab overflow-hidden rounded-lg border transition-all duration-150 active:cursor-grabbing ${leftBorderClass} ${
        isDragging ? 'opacity-45 scale-[0.98] ring-2 ring-accent/30' : ''
      } ${
        item.isBlocked
          ? 'border-border-subtle bg-surface hover:border-rose-400/50'
          : 'border-border-subtle bg-surface hover:border-accent/60'
      }`}
    >
      {!compact && item.coverUrl && (
        <div className="h-24 w-full overflow-hidden border-b border-border-subtle bg-app">
          <img
            src={item.coverUrl}
            alt={`Portada de ${item.itemKey}`}
            loading="lazy"
            className="h-full w-full object-cover transition-transform duration-200 group-hover:scale-[1.02]"
          />
        </div>
      )}

      <div className="p-3">
        {compact ? (
          /* Vista compacta y clara: título, clave, avatar y solo 1 alerta accionable */
          <>
            <p
              className={`text-sm font-medium leading-snug ${
                item.status === 'DONE' ? 'text-text-secondary line-through' : 'text-text-primary'
              }`}
            >
              {item.title}
            </p>

            {item.isBlocked ? (
              <div
                title={item.blockReason ?? 'Tarea bloqueada'}
                className="mt-2 inline-flex max-w-full items-center gap-1 rounded border border-rose-300/60 bg-rose-500/10 px-1.5 py-0.5 text-[10px] font-medium text-rose-700 dark:border-rose-400/25 dark:bg-rose-500/10 dark:text-rose-300"
              >
                <AlertOctagon className="h-3 w-3 shrink-0" />
                <span className="truncate">{item.blockReason || 'Bloqueada'}</span>
              </div>
            ) : item.hasSuggestedCommits ? (
              <div
                className="ao-badge-warn mt-2 inline-flex items-center gap-1 rounded border px-1.5 py-0.5 text-[10px] font-medium"
                onClick={(e) => e.stopPropagation()}
              >
                <GitCommitHorizontal className="h-3 w-3 shrink-0" />
                <span>Commit</span>
                {suggestedLinkId && onConfirmCommit && (
                  <button
                    type="button"
                    disabled={commitBusy}
                    onClick={handleConfirm}
                    className="ml-0.5 inline-flex items-center gap-0.5 rounded bg-emerald-600 px-1 py-0.5 text-[10px] font-semibold text-white hover:bg-emerald-700 cursor-pointer"
                  >
                    <Check className="h-2.5 w-2.5" /> Ok
                  </button>
                )}
                {suggestedLinkId && onDismissCommit && (
                  <button
                    type="button"
                    disabled={commitBusy}
                    onClick={handleDismiss}
                    className="rounded p-0.5 hover:bg-black/10 dark:hover:bg-white/10 cursor-pointer"
                    title="Descartar"
                  >
                    <X className="h-2.5 w-2.5" />
                  </button>
                )}
              </div>
            ) : null}

            <div className="mt-2.5 flex items-center justify-between gap-2">
              <div className="flex flex-wrap items-center gap-2">
                <span className="font-mono text-[11px] text-text-secondary">{item.itemKey}</span>
                {showStoryPoints && item.storyPoints !== null && item.storyPoints !== undefined && (
                  <span className="text-[11px] font-medium tabular-nums text-text-secondary">
                    {item.storyPoints}p
                  </span>
                )}
                {item.latestCommitUrl && (
                  <a
                    href={item.latestCommitUrl}
                    target="_blank"
                    rel="noopener noreferrer"
                    onClick={(e) => e.stopPropagation()}
                    className="inline-flex items-center gap-0.5 rounded border border-border-subtle bg-app px-1.5 py-0.5 text-[10px] font-medium text-text-primary transition-colors hover:border-accent hover:text-accent"
                  >
                    {t('board.viewCode')}
                    <ExternalLink className="h-2.5 w-2.5 shrink-0 opacity-70" />
                  </a>
                )}
                {(item.openBlockerCount ?? 0) > 0 && (
                  <span
                    title={`Bloqueada por ${item.openBlockerCount} tarea(s) sin terminar`}
                    className="ao-badge-warn inline-flex items-center gap-0.5 rounded border px-1 py-0.5 text-[10px] font-medium tabular-nums"
                  >
                    <Link2 className="h-2.5 w-2.5" />
                    {item.openBlockerCount}
                  </span>
                )}
              </div>
              {item.assigneeName ? (
                <Avatar name={item.assigneeName} size="xs" />
              ) : (
                <span className="h-5 w-5 rounded-full border border-dashed border-border-subtle" title={t('board.unassigned')} />
              )}
            </div>
          </>
        ) : (
          /* Vista detallada con todos los metadatos */
          <>
            <div className="flex items-center justify-between gap-2">
              <span className="font-mono text-[11px] font-medium text-text-secondary">
                {item.itemKey}
              </span>
              <div className="flex items-center gap-1.5">
                {ageDays !== null && (
                  <span
                    title={`Lleva ${ageDays} días en ${item.status}`}
                    className={`inline-flex items-center gap-0.5 rounded border px-1 py-0.5 text-[10px] font-medium tabular-nums ${
                      ageDays >= 6 ? 'ao-badge-danger' : 'ao-badge-warn'
                    }`}
                  >
                    <Clock className="h-2.5 w-2.5" />
                    {ageDays}d
                  </span>
                )}
                <span
                  className={`inline-flex items-center rounded border px-1.5 py-0.5 text-[10px] font-medium ${
                    TYPE_BADGE_CLASSES[item.type]
                  }`}
                >
                  {getTypeLabel(item.type)}
                </span>
              </div>
            </div>

            <p
              className={`mt-2 text-sm font-medium leading-snug ${
                item.status === 'DONE' ? 'text-text-secondary line-through' : 'text-text-primary'
              }`}
            >
              {item.title}
            </p>

            {item.isBlocked && (
              <div
                title={item.blockReason ?? 'Tarea bloqueada'}
                className="mt-2 inline-flex max-w-full items-center gap-1 rounded border border-rose-300/60 bg-rose-500/10 px-1.5 py-0.5 text-[11px] font-medium text-rose-700 dark:border-rose-400/25 dark:bg-rose-500/10 dark:text-rose-300"
              >
                <AlertOctagon className="h-3 w-3 shrink-0" />
                <span className="truncate">{item.blockReason || 'Bloqueada'}</span>
              </div>
            )}

            {(item.latestCommitUrl || item.hasSuggestedCommits) && (
              <div className="mt-2.5 flex flex-wrap items-center gap-1.5">
                {item.latestCommitUrl && (
                  <a
                    href={item.latestCommitUrl}
                    target="_blank"
                    rel="noopener noreferrer"
                    onClick={(e) => e.stopPropagation()}
                    className="inline-flex items-center gap-1 rounded border border-border-subtle bg-app px-2 py-0.5 text-[11px] font-medium text-text-primary transition-colors hover:border-accent hover:text-accent"
                  >
                    <span>{t('board.viewCode')}</span>
                    <ExternalLink className="h-2.5 w-2.5 shrink-0 opacity-70" />
                  </a>
                )}
                {item.hasSuggestedCommits && (
                  <div
                    className="ao-badge-warn inline-flex flex-wrap items-center gap-1 rounded border px-1.5 py-0.5 text-[10px] font-medium"
                    onClick={(e) => e.stopPropagation()}
                  >
                    <GitCommitHorizontal className="h-3 w-3 shrink-0" />
                    <span>Sugerido</span>
                    {suggestedLinkId && onConfirmCommit && (
                      <button
                        type="button"
                        disabled={commitBusy}
                        onClick={handleConfirm}
                        title="Confirmar commit en 1 clic"
                        className="ml-0.5 inline-flex items-center gap-0.5 rounded bg-emerald-600 px-1 py-0.5 text-[10px] font-semibold text-white hover:bg-emerald-700 disabled:opacity-50 cursor-pointer"
                      >
                        <Check className="h-2.5 w-2.5" />
                        Ok
                      </button>
                    )}
                    {suggestedLinkId && onDismissCommit && (
                      <button
                        type="button"
                        disabled={commitBusy}
                        onClick={handleDismiss}
                        title="Descartar sugerencia"
                        className="inline-flex items-center justify-center rounded bg-black/10 p-0.5 hover:bg-black/20 disabled:opacity-50 cursor-pointer dark:bg-white/10 dark:hover:bg-white/20"
                      >
                        <X className="h-2.5 w-2.5" />
                      </button>
                    )}
                  </div>
                )}
              </div>
            )}

            <div className="mt-3 flex items-center justify-between gap-2 text-xs text-text-secondary">
              <div className="flex items-center gap-2">
                {showStoryPoints && item.storyPoints !== null && item.storyPoints !== undefined && (
                  <span
                    title="Story points"
                    className="inline-flex h-5 min-w-5 items-center justify-center rounded border border-border-subtle bg-app px-1.5 text-[11px] font-semibold tabular-nums text-text-primary"
                  >
                    {item.storyPoints}
                  </span>
                )}
                {item.checklistTotal > 0 && (
                  <span className="inline-flex items-center gap-1 tabular-nums">
                    <CheckSquare className="h-3.5 w-3.5" />
                    {item.checklistCompleted}/{item.checklistTotal}
                  </span>
                )}
                {item.attachmentCount > 0 && (
                  <span
                    title={`${item.attachmentCount} adjunto(s)`}
                    className="inline-flex items-center gap-0.5 tabular-nums"
                  >
                    <Paperclip className="h-3 w-3" />
                    {item.attachmentCount}
                  </span>
                )}
                {(item.openBlockerCount ?? 0) > 0 && (
                  <span
                    title={`Bloqueada por ${item.openBlockerCount} tarea(s) sin terminar`}
                    className="ao-badge-warn inline-flex items-center gap-0.5 rounded border px-1 py-0.5 text-[10px] font-medium tabular-nums"
                  >
                    <Link2 className="h-2.5 w-2.5" />
                    Bloq. ({item.openBlockerCount})
                  </span>
                )}
              </div>

              {item.assigneeName ? (
                <Avatar name={item.assigneeName} size="sm" />
              ) : (
                <span className="text-[11px] text-text-secondary/70">Sin asignar</span>
              )}
            </div>
          </>
        )}
      </div>
    </div>
  );
}
