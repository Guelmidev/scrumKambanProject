import { useEffect, useState, type FormEvent } from 'react';
import { useNavigate } from 'react-router-dom';
import { Check, Copy, Loader2, X } from 'lucide-react';
import { useWorkspace } from '../context/WorkspaceContext';
import { useToast } from './ToastProvider';
import type { Methodology, Project } from '../types/api';

const METHODOLOGY_OPTIONS: {
  value: Methodology;
  label: string;
  description: string;
}[] = [
  {
    value: 'SCRUM',
    label: 'Scrum',
    description: 'Sprints, estimación Fibonacci, WIP y burndown.',
  },
  {
    value: 'KANBAN',
    label: 'Kanban',
    description: 'Flujo continuo con límites WIP y métricas de flujo.',
  },
  {
    value: 'SIMPLE',
    label: 'Simple',
    description: 'Tablero ligero sin sprints ni límites WIP.',
  },
];

export function CreateTeamProjectModal() {
  const navigate = useNavigate();
  const {
    teams,
    selectedTeamId,
    modalMode,
    closeModal,
    openModal,
    selectProject,
    createTeam,
    createProject,
    acceptInvitation,
  } = useWorkspace();
  const { showSuccess, showError } = useToast();

  const [teamName, setTeamName] = useState('');
  const [targetTeamId, setTargetTeamId] = useState('');
  const [projectName, setProjectName] = useState('');
  const [projectKey, setProjectKey] = useState('');
  const [methodology, setMethodology] = useState<Methodology>('SCRUM');
  const [useBasicTemplate, setUseBasicTemplate] = useState(true);
  const [inviteCode, setInviteCode] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [createdProject, setCreatedProject] = useState<Project | null>(null);
  const [copied, setCopied] = useState(false);

  useEffect(() => {
    if (!modalMode) {
      setTeamName('');
      setProjectName('');
      setProjectKey('');
      setMethodology('SCRUM');
      setUseBasicTemplate(true);
      setInviteCode('');
      setCreatedProject(null);
      setCopied(false);
      return;
    }
    setTargetTeamId(selectedTeamId ?? teams[0]?.id ?? '');
  }, [modalMode, selectedTeamId, teams]);

  if (!modalMode) return null;

  const handleCreateTeam = async (e: FormEvent) => {
    e.preventDefault();
    if (!teamName.trim()) return;
    setSubmitting(true);
    try {
      const team = await createTeam(teamName.trim());
      setTargetTeamId(team.id);
      showSuccess(`Equipo "${team.name}" creado.`);
      openModal('project');
    } catch (err) {
      showError(err, 'No se pudo crear el equipo.');
    } finally {
      setSubmitting(false);
    }
  };

  const handleCreateProject = async (e: FormEvent) => {
    e.preventDefault();
    const teamId = targetTeamId || selectedTeamId || teams[0]?.id;
    if (!teamId || !projectName.trim()) return;
    setSubmitting(true);
    try {
      const created = await createProject(teamId, {
        name: projectName.trim(),
        projectKey: projectKey.trim() ? projectKey.trim().toUpperCase() : undefined,
        methodology,
        useBasicTemplate,
      });
      setCreatedProject(created);
      showSuccess(`Proyecto "${created.name}" creado.`);
    } catch (err) {
      showError(err, 'No se pudo crear el proyecto.');
    } finally {
      setSubmitting(false);
    }
  };

  const handleJoinTeam = async (e: FormEvent) => {
    e.preventDefault();
    if (!inviteCode.trim()) return;
    setSubmitting(true);
    try {
      await acceptInvitation(inviteCode.trim());
      showSuccess('Te has unido al equipo correctamente.');
      closeModal();
    } catch (err) {
      showError(err, 'No se pudo aceptar la invitación.');
    } finally {
      setSubmitting(false);
    }
  };

  const handleCopyCode = async (code: string) => {
    try {
      await navigator.clipboard.writeText(code);
      setCopied(true);
      window.setTimeout(() => setCopied(false), 2000);
    } catch {
      showError(new Error('No se pudo copiar automáticamente. Cópialo manualmente.'));
    }
  };

  const title =
    modalMode === 'team'
      ? 'Crear nuevo equipo'
      : modalMode === 'join'
        ? 'Unirse a un equipo'
        : createdProject
          ? 'Proyecto listo'
          : 'Crear nuevo proyecto';

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-labelledby="workspace-modal-title"
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/40 p-4"
      onClick={closeModal}
    >
      <div
        className="w-full max-w-lg rounded-lg border border-border-subtle bg-surface p-6"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="flex items-start justify-between gap-4">
          <div>
            <h2 id="workspace-modal-title" className="text-base font-semibold tracking-tight">
              {title}
            </h2>
            {!createdProject && (
              <div className="mt-2 flex items-center gap-1 rounded-md border border-border-subtle bg-app p-0.5 text-xs">
                <button
                  type="button"
                  onClick={() => openModal('team')}
                  className={`rounded px-2.5 py-1 font-medium transition-colors cursor-pointer ${
                    modalMode === 'team'
                      ? 'bg-surface text-text-primary'
                      : 'text-text-secondary hover:text-text-primary'
                  }`}
                >
                  Equipo
                </button>
                <button
                  type="button"
                  disabled={teams.length === 0}
                  onClick={() => openModal('project')}
                  className={`rounded px-2.5 py-1 font-medium transition-colors disabled:opacity-40 cursor-pointer ${
                    modalMode === 'project'
                      ? 'bg-surface text-text-primary'
                      : 'text-text-secondary hover:text-text-primary'
                  }`}
                >
                  Proyecto
                </button>
                <button
                  type="button"
                  onClick={() => openModal('join')}
                  className={`rounded px-2.5 py-1 font-medium transition-colors cursor-pointer ${
                    modalMode === 'join'
                      ? 'bg-surface text-text-primary'
                      : 'text-text-secondary hover:text-text-primary'
                  }`}
                >
                  Código
                </button>
              </div>
            )}
          </div>

          <button
            type="button"
            onClick={closeModal}
            aria-label="Cerrar modal"
            className="inline-flex h-8 w-8 items-center justify-center rounded-md text-text-secondary transition-colors hover:bg-app hover:text-text-primary cursor-pointer"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        {createdProject ? (
          <div className="mt-5 space-y-4">
            <p className="text-sm text-text-secondary">
              El proyecto <strong className="text-text-primary">{createdProject.name}</strong> (
              {createdProject.projectKey}) se ha creado en modo{' '}
              <strong className="text-text-primary">{createdProject.methodology}</strong>.
            </p>

            {createdProject.invitationCode && (
              <div className="rounded-lg border border-border-subtle bg-app p-4">
                <p className="text-xs font-medium text-text-secondary">
                  Código de invitación del equipo
                </p>
                <div className="mt-2 flex items-center justify-between gap-3">
                  <code className="text-lg font-semibold tracking-wider text-text-primary">
                    {createdProject.invitationCode}
                  </code>
                  <button
                    type="button"
                    onClick={() => handleCopyCode(createdProject.invitationCode!)}
                    className="inline-flex items-center gap-1.5 rounded-md border border-border-subtle bg-surface px-3 py-1.5 text-xs font-medium text-text-primary transition-colors hover:border-accent cursor-pointer"
                  >
                    {copied ? (
                      <>
                        <Check className="h-3.5 w-3.5 text-accent" />
                        Copiado
                      </>
                    ) : (
                      <>
                        <Copy className="h-3.5 w-3.5" />
                        Copiar código
                      </>
                    )}
                  </button>
                </div>
                <p className="mt-2 text-xs text-text-secondary">
                  Compártelo con tu equipo para que se unan directamente.
                </p>
              </div>
            )}

            <div className="flex justify-end">
              <button
                type="button"
                onClick={() => {
                  const projectId = createdProject.id;
                  selectProject(projectId);
                  closeModal();
                  navigate(`/projects/${projectId}/board`);
                }}
                className="rounded-md bg-accent px-4 py-2 text-sm font-medium text-white transition-colors hover:bg-accent-hover cursor-pointer"
              >
                Ir al proyecto
              </button>
            </div>
          </div>
        ) : modalMode === 'team' ? (
          <form onSubmit={handleCreateTeam} className="mt-5 space-y-4">
            <div>
              <label htmlFor="team-name" className="block text-xs font-medium text-text-secondary">
                Nombre del equipo
              </label>
              <input
                id="team-name"
                type="text"
                required
                maxLength={120}
                value={teamName}
                onChange={(e) => setTeamName(e.target.value)}
                placeholder="Ej. Equipo Producto"
                className="mt-1.5 w-full rounded-md border border-border-subtle bg-app px-3 py-2 text-sm text-text-primary outline-none focus:border-accent"
              />
            </div>

            <div className="flex justify-end gap-2">
              <button
                type="button"
                onClick={closeModal}
                className="rounded-md border border-border-subtle bg-surface px-3.5 py-2 text-sm font-medium text-text-secondary hover:text-text-primary cursor-pointer"
              >
                Cancelar
              </button>
              <button
                type="submit"
                disabled={submitting}
                className="inline-flex items-center gap-2 rounded-md bg-accent px-4 py-2 text-sm font-medium text-white transition-colors hover:bg-accent-hover disabled:opacity-60 cursor-pointer"
              >
                {submitting && <Loader2 className="h-4 w-4 animate-spin" />}
                Crear equipo
              </button>
            </div>
          </form>
        ) : modalMode === 'join' ? (
          <form onSubmit={handleJoinTeam} className="mt-5 space-y-4">
            <div>
              <label htmlFor="invite-code" className="block text-xs font-medium text-text-secondary">
                Código de invitación
              </label>
              <input
                id="invite-code"
                type="text"
                required
                value={inviteCode}
                onChange={(e) => setInviteCode(e.target.value.toUpperCase())}
                placeholder="PRJ-4X9K"
                className="mt-1.5 w-full rounded-md border border-border-subtle bg-app px-3 py-2 text-sm uppercase tracking-wider text-text-primary outline-none focus:border-accent"
              />
            </div>

            <div className="flex justify-end gap-2">
              <button
                type="button"
                onClick={closeModal}
                className="rounded-md border border-border-subtle bg-surface px-3.5 py-2 text-sm font-medium text-text-secondary hover:text-text-primary cursor-pointer"
              >
                Cancelar
              </button>
              <button
                type="submit"
                disabled={submitting}
                className="inline-flex items-center gap-2 rounded-md bg-accent px-4 py-2 text-sm font-medium text-white transition-colors hover:bg-accent-hover disabled:opacity-60 cursor-pointer"
              >
                {submitting && <Loader2 className="h-4 w-4 animate-spin" />}
                Unirme al equipo
              </button>
            </div>
          </form>
        ) : (
          <form onSubmit={handleCreateProject} className="mt-5 space-y-4">
            <div>
              <label
                htmlFor="project-team"
                className="block text-xs font-medium text-text-secondary"
              >
                Equipo
              </label>
              <select
                id="project-team"
                value={targetTeamId}
                onChange={(e) => setTargetTeamId(e.target.value)}
                required
                className="mt-1.5 w-full rounded-md border border-border-subtle bg-app px-3 py-2 text-sm text-text-primary outline-none focus:border-accent"
              >
                {teams.map((team) => (
                  <option key={team.id} value={team.id}>
                    {team.name}
                  </option>
                ))}
              </select>
            </div>

            <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
              <div className="sm:col-span-2">
                <label
                  htmlFor="project-name"
                  className="block text-xs font-medium text-text-secondary"
                >
                  Nombre del proyecto
                </label>
                <input
                  id="project-name"
                  type="text"
                  required
                  maxLength={120}
                  value={projectName}
                  onChange={(e) => setProjectName(e.target.value)}
                  placeholder="Ej. Portal Clientes"
                  className="mt-1.5 w-full rounded-md border border-border-subtle bg-app px-3 py-2 text-sm text-text-primary outline-none focus:border-accent"
                />
              </div>
              <div>
                <label
                  htmlFor="project-key"
                  className="block text-xs font-medium text-text-secondary"
                >
                  Clave (opcional)
                </label>
                <input
                  id="project-key"
                  type="text"
                  maxLength={10}
                  value={projectKey}
                  onChange={(e) => setProjectKey(e.target.value.toUpperCase())}
                  placeholder="PRJ"
                  className="mt-1.5 w-full rounded-md border border-border-subtle bg-app px-3 py-2 text-sm uppercase text-text-primary outline-none focus:border-accent"
                />
              </div>
            </div>

            <div>
              <span className="block text-xs font-medium text-text-secondary">Metodología</span>
              <div className="mt-1.5 grid grid-cols-1 gap-2 sm:grid-cols-3">
                {METHODOLOGY_OPTIONS.map((opt) => {
                  const active = methodology === opt.value;
                  return (
                    <button
                      key={opt.value}
                      type="button"
                      onClick={() => setMethodology(opt.value)}
                      className={`rounded-md border p-3 text-left transition-colors cursor-pointer ${
                        active
                          ? 'border-accent bg-accent/10 text-text-primary'
                          : 'border-border-subtle bg-app text-text-secondary hover:border-text-secondary'
                      }`}
                    >
                      <div className="text-xs font-semibold text-text-primary">{opt.label}</div>
                      <p className="mt-1 text-[11px] leading-snug text-text-secondary">
                        {opt.description}
                      </p>
                    </button>
                  );
                })}
              </div>
            </div>

            <label className="flex cursor-pointer items-center gap-2.5 rounded-md border border-border-subtle bg-app px-3 py-2.5">
              <input
                type="checkbox"
                checked={useBasicTemplate}
                onChange={(e) => setUseBasicTemplate(e.target.checked)}
                className="h-4 w-4 accent-[#714B67]"
              />
              <span className="text-sm text-text-primary">Iniciar con plantilla básica</span>
            </label>

            <div className="flex justify-end gap-2">
              <button
                type="button"
                onClick={closeModal}
                className="rounded-md border border-border-subtle bg-surface px-3.5 py-2 text-sm font-medium text-text-secondary hover:text-text-primary cursor-pointer"
              >
                Cancelar
              </button>
              <button
                type="submit"
                disabled={submitting}
                className="inline-flex items-center gap-2 rounded-md bg-accent px-4 py-2 text-sm font-medium text-white transition-colors hover:bg-accent-hover disabled:opacity-60 cursor-pointer"
              >
                {submitting && <Loader2 className="h-4 w-4 animate-spin" />}
                Crear proyecto
              </button>
            </div>
          </form>
        )}
      </div>
    </div>
  );
}
