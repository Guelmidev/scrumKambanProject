import { useState, type FormEvent } from 'react';
import { Plus, X } from 'lucide-react';
import { KanbanCard } from './KanbanCard';
import { useI18n } from '../i18n/I18nContext';
import {
  canManageItems,
  getBoardColumns,
  getColumnWipLimit,
  getStatusLabel,
  isStoryPointsEnabled,
} from '../utils/methodology';
import type { BacklogItem, ItemStatus, Project } from '../types/api';

interface KanbanBoardProps {
  project: Project;
  items: BacklogItem[];
  compactCards?: boolean;
  onQuickCreate: (title: string, status: ItemStatus) => Promise<void>;
  onTransition: (item: BacklogItem, targetStatus: ItemStatus) => Promise<void>;
  onOpenItem: (itemId: string) => void;
  onConfirmCommit?: (item: BacklogItem, linkId: string) => Promise<void>;
  onDismissCommit?: (item: BacklogItem, linkId: string) => Promise<void>;
}

export function KanbanBoard({
  project,
  items,
  compactCards = true,
  onQuickCreate,
  onTransition,
  onOpenItem,
  onConfirmCommit,
  onDismissCommit,
}: KanbanBoardProps) {
  const { t } = useI18n();
  const columns = getBoardColumns(project.methodology, project.simpleUseInReview);
  const showStoryPoints = isStoryPointsEnabled(project.methodology);
  const canCreate = canManageItems(project.myRole);

  const [draggingItem, setDraggingItem] = useState<BacklogItem | null>(null);
  const [dragOverColumn, setDragOverColumn] = useState<ItemStatus | null>(null);
  const [creatingColumn, setCreatingColumn] = useState<ItemStatus | null>(null);
  const [newTitle, setNewTitle] = useState('');
  const [submitting, setSubmitting] = useState(false);

  const handleQuickSubmit = async (e: FormEvent, status: ItemStatus) => {
    e.preventDefault();
    const trimmed = newTitle.trim();
    if (!trimmed) return;
    setSubmitting(true);
    try {
      await onQuickCreate(trimmed, status);
      setNewTitle('');
      setCreatingColumn(null);
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="flex flex-1 gap-3 overflow-x-auto pb-4">
      {columns.map((status) => {
        const columnItems = items.filter((item) => item.status === status);
        const wipLimit = getColumnWipLimit(project, status);
        const wipExceeded = wipLimit !== null && columnItems.length > wipLimit;
        const wipFull = wipLimit !== null && columnItems.length === wipLimit;
        const isOver = dragOverColumn === status && draggingItem?.status !== status;

        return (
          <section
            key={status}
            onDragOver={(e) => {
              e.preventDefault();
              e.dataTransfer.dropEffect = 'move';
              if (dragOverColumn !== status) {
                setDragOverColumn(status);
              }
            }}
            onDragLeave={(e) => {
              if (e.currentTarget.contains(e.relatedTarget as Node)) {
                return;
              }
              if (dragOverColumn === status) {
                setDragOverColumn(null);
              }
            }}
            onDrop={(e) => {
              e.preventDefault();
              setDragOverColumn(null);
              const draggedId = e.dataTransfer.getData('text/plain');
              const source =
                draggingItem ?? items.find((it) => it.id === draggedId) ?? null;
              setDraggingItem(null);
              if (!source || source.status === status) return;
              void onTransition(source, status);
            }}
            className={`flex min-w-[240px] flex-1 flex-col rounded-lg border bg-app/70 p-3 transition-all duration-150 ${
              isOver
                ? 'border-accent/80 bg-accent/5 ring-2 ring-accent/20'
                : 'border-border-subtle'
            }`}
          >
            <div className="mb-3 flex items-center justify-between gap-2 px-0.5">
              <div className="flex items-center gap-2 min-w-0">
                <h2 className="truncate text-xs font-semibold uppercase tracking-wide text-text-primary">
                  {getStatusLabel(status)}
                </h2>
                <span
                  className={`inline-flex items-center rounded border px-1.5 py-0.5 text-[11px] font-semibold tabular-nums ${
                    wipExceeded
                      ? 'border-red-300 bg-red-50 text-red-700 dark:border-red-900/70 dark:bg-red-950/40 dark:text-red-300'
                      : wipFull
                        ? 'border-amber-300 bg-amber-50 text-amber-800 dark:border-amber-900/70 dark:bg-amber-950/40 dark:text-amber-300'
                        : 'border-border-subtle bg-surface text-text-secondary'
                  }`}
                >
                  {wipLimit !== null ? `${columnItems.length} / ${wipLimit}` : columnItems.length}
                </span>
              </div>

              {canCreate && (
                <button
                  type="button"
                  onClick={() => {
                    setCreatingColumn(creatingColumn === status ? null : status);
                    setNewTitle('');
                  }}
                  aria-label={t('board.quickCreateAria', { status: getStatusLabel(status) })}
                  title={t('board.quickCreateTooltip')}
                  className="inline-flex h-6 w-6 items-center justify-center rounded-md text-text-secondary transition-colors hover:bg-surface hover:text-accent cursor-pointer"
                >
                  <Plus className="h-4 w-4" />
                </button>
              )}
            </div>

            {canCreate && creatingColumn === status && (
              <form
                onSubmit={(e) => handleQuickSubmit(e, status)}
                className="mb-2.5 rounded-lg border border-accent bg-surface p-2.5"
              >
                <input
                  type="text"
                  autoFocus
                  required
                  value={newTitle}
                  onChange={(e) => setNewTitle(e.target.value)}
                  onKeyDown={(e) => {
                    if (e.key === 'Escape') {
                      setCreatingColumn(null);
                      setNewTitle('');
                    }
                  }}
                  placeholder="Título de la tarea…"
                  className="w-full bg-transparent text-sm text-text-primary outline-none placeholder:text-text-secondary"
                />
                <div className="mt-2 flex items-center justify-end gap-1.5">
                  <button
                    type="button"
                    onClick={() => {
                      setCreatingColumn(null);
                      setNewTitle('');
                    }}
                    className="inline-flex h-6 w-6 items-center justify-center rounded text-text-secondary hover:bg-app hover:text-text-primary cursor-pointer"
                    aria-label="Cancelar"
                  >
                    <X className="h-3.5 w-3.5" />
                  </button>
                  <button
                    type="submit"
                    disabled={submitting || !newTitle.trim()}
                    className="rounded bg-accent px-2.5 py-1 text-xs font-medium text-white hover:bg-accent-hover disabled:opacity-50 cursor-pointer"
                  >
                    {submitting ? 'Añadiendo…' : 'Añadir'}
                  </button>
                </div>
              </form>
            )}

            <div className="flex flex-1 flex-col gap-2.5">
              {columnItems.length === 0 ? (
                <div className="flex flex-1 items-center justify-center rounded-md border border-dashed border-border-subtle py-8 text-xs text-text-secondary">
                  {t('board.dragHere')}
                </div>
              ) : (
                columnItems.map((item) => (
                  <KanbanCard
                    key={item.id}
                    item={item}
                    showStoryPoints={showStoryPoints}
                    compact={compactCards}
                    isDragging={draggingItem?.id === item.id}
                    onOpen={onOpenItem}
                    onConfirmCommit={onConfirmCommit}
                    onDismissCommit={onDismissCommit}
                    onDragStart={setDraggingItem}
                    onDragEnd={() => {
                      setDraggingItem(null);
                      setDragOverColumn(null);
                    }}
                  />
                ))
              )}
            </div>
          </section>
        );
      })}
    </div>
  );
}
