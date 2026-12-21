import { AlertOctagon, CheckSquare, ExternalLink, GitCommitHorizontal } from 'lucide-react';
import { getInitials, TYPE_LABELS } from '../utils/methodology';
import type { BacklogItem, ItemType } from '../types/api';

interface KanbanCardProps {
  item: BacklogItem;
  showStoryPoints: boolean;
  onOpen: (itemId: string) => void;
  onDragStart: (item: BacklogItem) => void;
  onDragEnd: () => void;
}

const TYPE_BADGE_CLASSES: Record<ItemType, string> = {
  STORY:
    'border-sky-200 bg-sky-50 text-sky-800 dark:border-sky-900/60 dark:bg-sky-950/40 dark:text-sky-300',
  BUG:
    'border-amber-200 bg-amber-50 text-amber-800 dark:border-amber-900/60 dark:bg-amber-950/40 dark:text-amber-300',
  TASK:
    'border-border-subtle bg-app text-text-secondary',
};

export function KanbanCard({
  item,
  showStoryPoints,
  onOpen,
  onDragStart,
  onDragEnd,
}: KanbanCardProps) {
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
      className={`group cursor-grab rounded-lg border p-3 transition-colors active:cursor-grabbing ${
        item.isBlocked
          ? 'border-red-300 bg-red-50/40 hover:border-red-400 dark:border-red-900/70 dark:bg-red-950/20'
          : 'border-border-subtle bg-surface hover:border-accent/60'
      }`}
    >
      <div className="flex items-center justify-between gap-2">
        <span className="font-mono text-[11px] font-medium text-text-secondary">
          {item.itemKey}
        </span>
        <span
          className={`inline-flex items-center rounded border px-1.5 py-0.5 text-[10px] font-medium ${
            TYPE_BADGE_CLASSES[item.type]
          }`}
        >
          {TYPE_LABELS[item.type]}
        </span>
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
          className="mt-2 inline-flex max-w-full items-center gap-1 rounded border border-red-200 bg-red-50 px-1.5 py-0.5 text-[11px] font-medium text-red-700 dark:border-red-900/70 dark:bg-red-950/50 dark:text-red-300"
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
              <span>Ver código ↗</span>
              <ExternalLink className="h-2.5 w-2.5 shrink-0 opacity-70" />
            </a>
          )}
          {item.hasSuggestedCommits && (
            <span
              title="Hay un commit sugerido pendiente de confirmación"
              className="inline-flex items-center gap-1 rounded border border-amber-200 bg-amber-50 px-1.5 py-0.5 text-[10px] font-medium text-amber-800 dark:border-amber-900/70 dark:bg-amber-950/40 dark:text-amber-300"
            >
              <GitCommitHorizontal className="h-3 w-3 shrink-0" />
              Commit sugerido
            </span>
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
        </div>

        {item.assigneeName ? (
          <span
            title={item.assigneeName}
            className="inline-flex h-6 w-6 items-center justify-center rounded-full bg-accent/15 text-[10px] font-semibold text-accent"
          >
            {getInitials(item.assigneeName)}
          </span>
        ) : (
          <span className="text-[11px] text-text-secondary/70">Sin asignar</span>
        )}
      </div>
    </div>
  );
}
