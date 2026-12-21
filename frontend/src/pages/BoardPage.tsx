import { useCallback, useEffect, useMemo, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import {
  AlertOctagon,
  KanbanSquare,
  List,
  Loader2,
  User,
} from 'lucide-react';
import { itemApi } from '../api/endpoints';
import { useAuth } from '../context/AuthContext';
import { useWorkspace } from '../context/WorkspaceContext';
import { useToast } from '../components/ToastProvider';
import { KanbanBoard } from '../components/KanbanBoard';
import { TaskListView } from '../components/TaskListView';
import { TaskDetailDrawer } from '../components/TaskDetailDrawer';
import {
  getBoardColumns,
  METHODOLOGY_LABELS,
  STATUS_LABELS,
} from '../utils/methodology';
import type { BacklogItem, ItemStatus, UpdateItemRequest } from '../types/api';

type ViewMode = 'board' | 'list';

export function BoardPage() {
  const { user } = useAuth();
  const { selectedTeam, selectedProject, loadingProject, searchQuery, openModal } = useWorkspace();
  const { showError, showSuccess, showUndo } = useToast();
  const [searchParams, setSearchParams] = useSearchParams();

  const [viewMode, setViewMode] = useState<ViewMode>('board');
  const [items, setItems] = useState<BacklogItem[]>([]);
  const [loading, setLoading] = useState(false);
  const [onlyMine, setOnlyMine] = useState(false);
  const [onlyBlocked, setOnlyBlocked] = useState(false);
  const [statusFilter, setStatusFilter] = useState<ItemStatus | 'ALL'>('ALL');
  const [activeItemId, setActiveItemId] = useState<string | null>(() => searchParams.get('item'));

  useEffect(() => {
    const paramItem = searchParams.get('item');
    if (paramItem) {
      setActiveItemId(paramItem);
    }
  }, [searchParams]);

  const loadItems = useCallback(async () => {
    if (!selectedProject?.id) {
      setItems([]);
      return;
    }
    setLoading(true);
    try {
      const data = await itemApi.listItems(selectedProject.id);
      setItems(data);
    } catch (err) {
      showError(err, 'No se pudieron cargar las tareas del proyecto.');
    } finally {
      setLoading(false);
    }
  }, [selectedProject?.id, showError]);

  useEffect(() => {
    void loadItems();
  }, [loadItems]);

  const handleCloseDrawer = useCallback(() => {
    setActiveItemId(null);
    if (searchParams.has('item')) {
      const next = new URLSearchParams(searchParams);
      next.delete('item');
      setSearchParams(next, { replace: true });
    }
  }, [searchParams, setSearchParams]);

  const handleOpenDrawer = useCallback(
    (itemId: string) => {
      setActiveItemId(itemId);
    },
    []
  );

  const handleQuickCreate = useCallback(
    async (title: string, status: ItemStatus) => {
      if (!selectedProject) return;
      try {
        const created = await itemApi.createItem(selectedProject.id, { title, status });
        setItems((prev) => [...prev, created]);
        showSuccess(`Tarea ${created.itemKey} creada.`);
      } catch (err) {
        showError(err, 'No se pudo crear la tarea.');
      }
    },
    [selectedProject, showError, showSuccess]
  );

  const handleTransition = useCallback(
    async (item: BacklogItem, targetStatus: ItemStatus): Promise<BacklogItem | null> => {
      if (item.status === targetStatus) return item;
      const previousStatus = item.status;
      const previousVersion = item.version;

      // Actualización optimista
      setItems((prev) =>
        prev.map((it) => (it.id === item.id ? { ...it, status: targetStatus } : it))
      );

      try {
        const updated = await itemApi.transitionItem(item.id, {
          targetStatus,
          version: previousVersion,
        });
        setItems((prev) => prev.map((it) => (it.id === updated.id ? updated : it)));

        showUndo(
          `${updated.itemKey} movida a ${STATUS_LABELS[targetStatus]}`,
          async () => {
            try {
              const reverted = await itemApi.transitionItem(updated.id, {
                targetStatus: previousStatus,
                version: updated.version,
              });
              setItems((prev) => prev.map((it) => (it.id === reverted.id ? reverted : it)));
            } catch (revertErr) {
              showError(revertErr, 'No se pudo deshacer el movimiento.');
              void loadItems();
            }
          },
          5000
        );

        return updated;
      } catch (err) {
        // Rollback inmediato ante error del backend
        setItems((prev) =>
          prev.map((it) =>
            it.id === item.id ? { ...it, status: previousStatus, version: previousVersion } : it
          )
        );
        showError(err, 'No se pudo mover la tarea.');
        return null;
      }
    },
    [loadItems, showError, showUndo]
  );

  const handleInlineUpdate = useCallback(
    async (item: BacklogItem, patch: UpdateItemRequest) => {
      try {
        const updated = await itemApi.updateItem(item.id, { ...patch, version: item.version });
        setItems((prev) => prev.map((it) => (it.id === updated.id ? updated : it)));
      } catch (err) {
        showError(err, 'No se pudo actualizar la tarea.');
      }
    },
    [showError]
  );

  const handleItemChanged = useCallback((updated: BacklogItem) => {
    setItems((prev) => prev.map((it) => (it.id === updated.id ? updated : it)));
  }, []);

  const handleItemDeleted = useCallback(
    (deleted: BacklogItem) => {
      setItems((prev) => prev.filter((it) => it.id !== deleted.id));
      showUndo(
        `Tarea ${deleted.itemKey} eliminada`,
        async () => {
          try {
            const restored = await itemApi.restoreItem(deleted.id);
            setItems((prev) => [...prev, restored]);
          } catch (err) {
            showError(err, 'No se pudo restaurar la tarea.');
          }
        },
        5000
      );
    },
    [showError, showUndo]
  );

  const filteredItems = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    return items.filter((item) => {
      if (onlyMine && (!user || item.assigneeId !== user.id)) return false;
      if (onlyBlocked && !item.isBlocked) return false;
      if (statusFilter !== 'ALL' && item.status !== statusFilter) return false;
      if (q) {
        const matchesTitle = item.title.toLowerCase().includes(q);
        const matchesKey = item.itemKey.toLowerCase().includes(q);
        if (!matchesTitle && !matchesKey) return false;
      }
      return true;
    });
  }, [items, onlyMine, onlyBlocked, statusFilter, searchQuery, user]);

  if (loadingProject) {
    return (
      <div className="flex flex-1 items-center justify-center p-10 text-sm text-text-secondary">
        <Loader2 className="mr-2 h-4 w-4 animate-spin text-accent" />
        Cargando proyecto…
      </div>
    );
  }

  if (!selectedProject) {
    return (
      <div className="flex flex-1 items-center justify-center p-6">
        <div className="w-full max-w-md rounded-lg border border-border-subtle bg-surface p-6 text-center">
          <h1 className="text-base font-semibold">Selecciona o crea un proyecto</h1>
          <p className="mt-2 text-sm text-text-secondary">
            Necesitas un proyecto activo para abrir el Tablero o la Vista Lista.
          </p>
          <div className="mt-5 flex justify-center gap-2">
            <Link
              to="/"
              className="rounded-md border border-border-subtle bg-surface px-3.5 py-2 text-sm font-medium text-text-primary hover:bg-app"
            >
              Volver al inicio
            </Link>
            <button
              type="button"
              onClick={() => openModal(selectedTeam ? 'project' : 'team')}
              className="rounded-md bg-accent px-3.5 py-2 text-sm font-medium text-white hover:bg-accent-hover cursor-pointer"
            >
              {selectedTeam ? 'Crear proyecto' : 'Crear equipo'}
            </button>
          </div>
        </div>
      </div>
    );
  }

  const columns = getBoardColumns(selectedProject.methodology, selectedProject.simpleUseInReview);
  const members = selectedTeam?.members ?? [];

  return (
    <div className="flex flex-1 flex-col px-5 py-5 space-y-4">
      {/* Cabecera y barra de controles */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <div className="flex items-center gap-2">
            <h1 className="text-lg font-semibold tracking-tight">{selectedProject.name}</h1>
            <span className="rounded border border-border-subtle bg-surface px-2 py-0.5 text-[11px] font-medium text-text-secondary">
              {METHODOLOGY_LABELS[selectedProject.methodology]}
            </span>
          </div>
        </div>

        <div className="inline-flex rounded-md border border-border-subtle bg-surface p-0.5 text-xs">
          <button
            type="button"
            onClick={() => setViewMode('board')}
            className={`inline-flex items-center gap-1.5 rounded px-2.5 py-1.5 font-medium transition-colors cursor-pointer ${
              viewMode === 'board'
                ? 'bg-accent text-white'
                : 'text-text-secondary hover:text-text-primary'
            }`}
          >
            <KanbanSquare className="h-3.5 w-3.5" />
            Tablero
          </button>
          <button
            type="button"
            onClick={() => setViewMode('list')}
            className={`inline-flex items-center gap-1.5 rounded px-2.5 py-1.5 font-medium transition-colors cursor-pointer ${
              viewMode === 'list'
                ? 'bg-accent text-white'
                : 'text-text-secondary hover:text-text-primary'
            }`}
          >
            <List className="h-3.5 w-3.5" />
            Vista Lista
          </button>
        </div>
      </div>

      {/* Filtros de 1 clic */}
      <div className="flex flex-wrap items-center gap-2">
        <button
          type="button"
          onClick={() => setOnlyMine((prev) => !prev)}
          className={`inline-flex items-center gap-1.5 rounded-md border px-2.5 py-1.5 text-xs font-medium transition-colors cursor-pointer ${
            onlyMine
              ? 'border-accent bg-accent/10 text-accent'
              : 'border-border-subtle bg-surface text-text-secondary hover:text-text-primary'
          }`}
        >
          <User className="h-3.5 w-3.5" />
          Mis tareas
        </button>

        <button
          type="button"
          onClick={() => setOnlyBlocked((prev) => !prev)}
          className={`inline-flex items-center gap-1.5 rounded-md border px-2.5 py-1.5 text-xs font-medium transition-colors cursor-pointer ${
            onlyBlocked
              ? 'border-red-400 bg-red-50 text-red-700 dark:border-red-900/70 dark:bg-red-950/40 dark:text-red-300'
              : 'border-border-subtle bg-surface text-text-secondary hover:text-text-primary'
          }`}
        >
          <AlertOctagon className="h-3.5 w-3.5" />
          Bloqueadas
        </button>

        <select
          value={statusFilter}
          onChange={(e) => setStatusFilter(e.target.value as ItemStatus | 'ALL')}
          aria-label="Filtrar por estado"
          className="rounded-md border border-border-subtle bg-surface px-2.5 py-1.5 text-xs text-text-primary outline-none focus:border-accent cursor-pointer"
        >
          <option value="ALL">Todos los estados</option>
          <option value="BACKLOG">{STATUS_LABELS.BACKLOG}</option>
          {columns.map((st) => (
            <option key={st} value={st}>
              {STATUS_LABELS[st]}
            </option>
          ))}
        </select>

        {(onlyMine || onlyBlocked || statusFilter !== 'ALL') && (
          <button
            type="button"
            onClick={() => {
              setOnlyMine(false);
              setOnlyBlocked(false);
              setStatusFilter('ALL');
            }}
            className="text-xs font-medium text-accent hover:underline cursor-pointer"
          >
            Limpiar filtros
          </button>
        )}

        {loading && (
          <span className="ml-auto inline-flex items-center gap-1.5 text-xs text-text-secondary">
            <Loader2 className="h-3.5 w-3.5 animate-spin" />
            Actualizando…
          </span>
        )}
      </div>

      {/* Vista principal */}
      {viewMode === 'board' ? (
        <KanbanBoard
          project={selectedProject}
          items={filteredItems}
          onQuickCreate={handleQuickCreate}
          onTransition={async (item, target) => {
            await handleTransition(item, target);
          }}
          onOpenItem={handleOpenDrawer}
        />
      ) : (
        <TaskListView
          project={selectedProject}
          items={filteredItems}
          members={members}
          onInlineUpdate={handleInlineUpdate}
          onTransition={async (item, target) => {
            await handleTransition(item, target);
          }}
          onOpenItem={handleOpenDrawer}
        />
      )}

      {/* Drawer lateral de detalle */}
      <TaskDetailDrawer
        itemId={activeItemId}
        project={selectedProject}
        members={members}
        onClose={handleCloseDrawer}
        onItemChanged={handleItemChanged}
        onItemDeleted={handleItemDeleted}
        onTransition={handleTransition}
      />
    </div>
  );
}
