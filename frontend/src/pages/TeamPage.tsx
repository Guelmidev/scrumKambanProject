import { useEffect, useMemo, useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import {
  AlertCircle,
  Copy,
  Crown,
  KeyRound,
  Loader2,
  LogOut,
  Mail,
  RefreshCw,
  Trash2,
  UserMinus,
  Users,
  X,
} from 'lucide-react';
import { ApiError } from '../api/client';
import { itemApi, teamApi } from '../api/endpoints';
import { useAuth } from '../context/AuthContext';
import { useWorkspace } from '../context/WorkspaceContext';
import { useToast } from '../components/ToastProvider';
import { Avatar } from '../components/Avatar';
import {
  canManageTeam,
  formatLocalDate,
  ROLE_LABELS,
} from '../utils/methodology';
import type { BacklogItem, Invitation, TeamRole } from '../types/api';

const ASSIGNABLE_ROLES: TeamRole[] = ['PO', 'SM', 'DEV'];

export function TeamPage() {
  const { user } = useAuth();
  const { selectedTeam, selectedProject, refreshTeams, openModal } = useWorkspace();
  const { showError, showSuccess } = useToast();

  const [projectItems, setProjectItems] = useState<BacklogItem[]>([]);

  useEffect(() => {
    if (!selectedProject?.id) {
      setProjectItems([]);
      return;
    }
    let active = true;
    itemApi
      .listItems(selectedProject.id)
      .then((data) => {
        if (active) setProjectItems(data);
      })
      .catch(() => {
        if (active) setProjectItems([]);
      });
    return () => {
      active = false;
    };
  }, [selectedProject?.id]);

  const workloadByUser = useMemo(() => {
    const map = new Map<string, { active: number; blocked: number; points: number }>();
    for (const it of projectItems) {
      if (!it.assigneeId) continue;
      const entry = map.get(it.assigneeId) ?? { active: 0, blocked: 0, points: 0 };
      if (it.status === 'IN_PROGRESS' || it.status === 'IN_REVIEW' || it.status === 'TODO') {
        entry.active += 1;
        entry.points += it.storyPoints ?? 0;
      }
      if (it.isBlocked && it.status !== 'DONE') {
        entry.blocked += 1;
      }
      map.set(it.assigneeId, entry);
    }
    return map;
  }, [projectItems]);

  const maxActive = useMemo(() => {
    let m = 1;
    workloadByUser.forEach((v) => {
      if (v.active > m) m = v.active;
    });
    return m;
  }, [workloadByUser]);

  const [actionError, setActionError] = useState<{ message: string; actionHint?: string } | null>(null);
  const [busyMemberId, setBusyMemberId] = useState<string | null>(null);

  // Code invitation form
  const [codeRole, setCodeRole] = useState<TeamRole>('DEV');
  const [codeMaxUses, setCodeMaxUses] = useState('');
  const [creatingCode, setCreatingCode] = useState(false);

  // Email invitation form
  const [targetEmail, setTargetEmail] = useState('');
  const [emailRole, setEmailRole] = useState<TeamRole>('DEV');
  const [creatingEmail, setCreatingEmail] = useState(false);

  const [revokingId, setRevokingId] = useState<string | null>(null);
  const [regeneratingId, setRegeneratingId] = useState<string | null>(null);
  const [deletingTeam, setDeletingTeam] = useState(false);

  if (!selectedTeam) {
    return (
      <div className="flex flex-1 items-center justify-center p-6">
        <div className="w-full max-w-md rounded-lg border border-border-subtle bg-surface p-6 text-center">
          <h1 className="text-base font-semibold">No perteneces a ningún equipo</h1>
          <p className="mt-2 text-sm text-text-secondary">
            Crea un equipo nuevo o únete mediante un código de invitación.
          </p>
          <div className="mt-5 flex justify-center gap-2">
            <button
              type="button"
              onClick={() => openModal('join')}
              className="rounded-md border border-border-subtle bg-surface px-3.5 py-2 text-sm font-medium text-text-primary hover:bg-app cursor-pointer"
            >
              Unirme con código
            </button>
            <button
              type="button"
              onClick={() => openModal('team')}
              className="rounded-md bg-accent px-3.5 py-2 text-sm font-medium text-white hover:bg-accent-hover cursor-pointer"
            >
              Crear equipo
            </button>
          </div>
        </div>
      </div>
    );
  }

  const isOwner = selectedTeam.myRole === 'OWNER';
  const canManage = canManageTeam(selectedTeam.myRole);
  const codeInvitations = selectedTeam.activeInvitations.filter((i) => i.type === 'CODE');
  const emailInvitations = selectedTeam.activeInvitations.filter((i) => i.type === 'EMAIL');

  const handleCopy = async (text: string) => {
    try {
      await navigator.clipboard.writeText(text);
      showSuccess(`Código ${text} copiado.`);
    } catch {
      showError(new Error('No se pudo copiar al portapapeles.'));
    }
  };

  const handleRoleChange = async (userId: string, role: TeamRole) => {
    setBusyMemberId(userId);
    setActionError(null);
    try {
      await teamApi.updateMemberRole(selectedTeam.id, userId, { role });
      await refreshTeams(selectedTeam.id);
      showSuccess('Rol actualizado.');
    } catch (err) {
      if (err instanceof ApiError) setActionError({ message: err.message, actionHint: err.actionHint });
      showError(err, 'No se pudo cambiar el rol.');
    } finally {
      setBusyMemberId(null);
    }
  };

  const handleTransferOwner = async (userId: string, memberName: string) => {
    const ok = window.confirm(
      `¿Seguro que deseas transferir el rol Owner a ${memberName}? Pasarás a tener otro rol en el equipo.`
    );
    if (!ok) return;
    await handleRoleChange(userId, 'OWNER');
  };

  const handleRemoveMember = async (userId: string, memberName: string, isSelf: boolean) => {
    const ok = window.confirm(
      isSelf
        ? `¿Seguro que quieres salir del equipo «${selectedTeam.name}»?`
        : `¿Seguro que deseas expulsar a ${memberName} del equipo?`
    );
    if (!ok) return;

    setBusyMemberId(userId);
    setActionError(null);
    try {
      await teamApi.removeMember(selectedTeam.id, userId);
      await refreshTeams(isSelf ? undefined : selectedTeam.id);
      showSuccess(isSelf ? 'Has salido del equipo.' : `${memberName} ha sido expulsado.`);
    } catch (err) {
      if (err instanceof ApiError) {
        setActionError({ message: err.message, actionHint: err.actionHint });
      }
      showError(err, 'No se pudo completar la operación.');
    } finally {
      setBusyMemberId(null);
    }
  };

  const handleCreateCode = async (e: FormEvent) => {
    e.preventDefault();
    setCreatingCode(true);
    setActionError(null);
    try {
      const parsedMax = codeMaxUses.trim() ? Number(codeMaxUses.trim()) : undefined;
      await teamApi.createInvitation(selectedTeam.id, {
        type: 'CODE',
        role: codeRole,
        maxUses: parsedMax && parsedMax >= 1 ? parsedMax : undefined,
      });
      await refreshTeams(selectedTeam.id);
      setCodeMaxUses('');
      showSuccess('Código de invitación generado.');
    } catch (err) {
      showError(err, 'No se pudo generar el código.');
    } finally {
      setCreatingCode(false);
    }
  };

  const handleRegenerateCode = async (inv: Invitation) => {
    setRegeneratingId(inv.id);
    setActionError(null);
    try {
      await teamApi.revokeInvitation(selectedTeam.id, inv.id);
      await teamApi.createInvitation(selectedTeam.id, {
        type: 'CODE',
        role: inv.role,
        maxUses: inv.maxUses ?? undefined,
      });
      await refreshTeams(selectedTeam.id);
      showSuccess('Código regenerado. El anterior ha sido revocado.');
    } catch (err) {
      showError(err, 'No se pudo regenerar el código.');
    } finally {
      setRegeneratingId(null);
    }
  };

  const handleCreateEmailInvite = async (e: FormEvent) => {
    e.preventDefault();
    if (!targetEmail.trim()) return;
    setCreatingEmail(true);
    setActionError(null);
    try {
      await teamApi.createInvitation(selectedTeam.id, {
        type: 'EMAIL',
        role: emailRole,
        targetEmail: targetEmail.trim(),
      });
      await refreshTeams(selectedTeam.id);
      setTargetEmail('');
      showSuccess('Invitación por email enviada.');
    } catch (err) {
      showError(err, 'No se pudo enviar la invitación.');
    } finally {
      setCreatingEmail(false);
    }
  };

  const handleRevoke = async (invId: string) => {
    setRevokingId(invId);
    try {
      await teamApi.revokeInvitation(selectedTeam.id, invId);
      await refreshTeams(selectedTeam.id);
      showSuccess('Invitación revocada.');
    } catch (err) {
      showError(err, 'No se pudo revocar la invitación.');
    } finally {
      setRevokingId(null);
    }
  };

  const handleDeleteTeam = async () => {
    const ok = window.confirm(
      `Esta acción eliminará permanentemente el equipo «${selectedTeam.name}» y todos sus proyectos. ¿Continuar?`
    );
    if (!ok) return;
    setDeletingTeam(true);
    try {
      await teamApi.deleteTeam(selectedTeam.id);
      await refreshTeams();
      showSuccess('Equipo eliminado.');
    } catch (err) {
      showError(err, 'No se pudo eliminar el equipo.');
    } finally {
      setDeletingTeam(false);
    }
  };

  return (
    <div className="mx-auto w-full max-w-6xl px-5 py-6 space-y-6">
      {/* Cabecera */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <div className="flex items-center gap-2">
            <Users className="h-5 w-5 text-accent" />
            <h1 className="text-lg font-semibold tracking-tight">Equipo: {selectedTeam.name}</h1>
          </div>
          <p className="mt-1 text-xs text-text-secondary">
            {selectedTeam.members.length} miembros · Tu rol:{' '}
            <strong className="text-text-primary">{ROLE_LABELS[selectedTeam.myRole]}</strong>
          </p>
        </div>
      </div>

      {/* Banner de error accionable (ej. OWNER_TRANSFER_REQUIRED) */}
      {actionError && (
        <div
          role="alert"
          className="flex items-start gap-3 rounded-lg border border-red-300 bg-red-50/70 p-4 text-sm text-red-900 dark:border-red-900/70 dark:bg-red-950/30 dark:text-red-200"
        >
          <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" />
          <div className="min-w-0 flex-1">
            <p className="font-medium">{actionError.message}</p>
            {actionError.actionHint && (
              <p className="mt-1 text-xs opacity-90">{actionError.actionHint}</p>
            )}
          </div>
          <button
            type="button"
            onClick={() => setActionError(null)}
            aria-label="Cerrar alerta"
            className="text-red-700 hover:opacity-75 dark:text-red-300 cursor-pointer"
          >
            <X className="h-4 w-4" />
          </button>
        </div>
      )}

      {/* Tabla de miembros */}
      <section className="overflow-hidden rounded-lg border border-border-subtle bg-surface">
        <div className="border-b border-border-subtle px-5 py-3.5">
          <h2 className="text-sm font-semibold text-text-primary">Miembros</h2>
        </div>

        <div className="overflow-x-auto">
          <table className="w-full min-w-[680px] border-collapse text-left text-xs">
            <thead>
              <tr className="border-b border-border-subtle bg-app/70 text-[11px] font-semibold uppercase tracking-wide text-text-secondary">
                <th className="px-5 py-2.5">Miembro</th>
                <th className="px-3 py-2.5">Email</th>
                <th className="px-3 py-2.5">GitHub</th>
                <th className="px-3 py-2.5">Carga activa</th>
                <th className="px-3 py-2.5">Rol</th>
                <th className="px-5 py-2.5 text-right">Acciones</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-border-subtle">
              {selectedTeam.members.map((member) => {
                const isSelf = user?.id === member.userId;
                const isMemberOwner = member.role === 'OWNER';
                const busy = busyMemberId === member.userId;

                return (
                  <tr key={member.userId} className="hover:bg-app/40">
                    <td className="px-5 py-3">
                      <div className="flex items-center gap-2.5">
                        <Avatar name={member.name} src={member.avatarUrl} size="md" />
                        <div className="min-w-0">
                          <p className="truncate font-medium text-text-primary">
                            {member.name}
                            {isSelf && (
                              <span className="ml-1.5 text-[10px] font-normal text-text-secondary">
                                (tú)
                              </span>
                            )}
                          </p>
                          <p className="text-[10px] text-text-secondary">
                            Desde {formatLocalDate(member.joinedAt)}
                          </p>
                        </div>
                      </div>
                    </td>
                    <td className="px-3 py-3 text-text-secondary">{member.email}</td>
                    <td className="px-3 py-3 font-mono text-[11px] text-text-secondary">
                      {member.githubUsername ? `@${member.githubUsername}` : '—'}
                    </td>
                    <td className="px-3 py-3">
                      {(() => {
                        const wl = workloadByUser.get(member.userId) ?? { active: 0, blocked: 0, points: 0 };
                        const widthPct = Math.round((wl.active / maxActive) * 100);
                        return (
                          <Link
                            to={selectedProject ? `/projects/${selectedProject.id}/board?assigneeId=${member.userId}` : `/board?assigneeId=${member.userId}`}
                            className="inline-flex flex-col gap-1 min-w-[110px] group"
                            title="Ver sus tareas en el tablero"
                          >
                            <div className="flex items-center gap-1.5 text-[11px] tabular-nums">
                              <span className="font-semibold text-text-primary group-hover:text-accent">
                                {wl.active} activa{wl.active === 1 ? '' : 's'}
                              </span>
                              {wl.points > 0 && (
                                <span className="text-text-secondary">· {wl.points}p</span>
                              )}
                              {wl.blocked > 0 && (
                                <span className="ao-badge-danger rounded border px-1 text-[10px] font-medium">
                                  {wl.blocked} blq
                                </span>
                              )}
                            </div>
                            <div className="h-1.5 w-24 overflow-hidden rounded-full bg-app">
                              <div
                                className={`h-full rounded-full transition-[width] ${
                                  wl.blocked > 0 ? 'bg-red-500' : 'bg-accent'
                                }`}
                                style={{ width: `${wl.active > 0 ? Math.max(12, widthPct) : 0}%` }}
                              />
                            </div>
                          </Link>
                        );
                      })()}
                    </td>
                    <td className="px-3 py-3">
                      {canManage && !isMemberOwner ? (
                        <select
                          value={member.role}
                          disabled={busy}
                          onChange={(e) =>
                            void handleRoleChange(member.userId, e.target.value as TeamRole)
                          }
                          aria-label={`Rol de ${member.name}`}
                          className="rounded border border-border-subtle bg-app px-2 py-1 text-xs text-text-primary outline-none focus:border-accent cursor-pointer disabled:opacity-50"
                        >
                          {ASSIGNABLE_ROLES.map((r) => (
                            <option key={r} value={r}>
                              {ROLE_LABELS[r]}
                            </option>
                          ))}
                        </select>
                      ) : (
                        <span
                          className={`inline-flex items-center gap-1 rounded border px-2 py-0.5 text-[11px] font-medium ${
                            isMemberOwner
                              ? 'border-accent/40 bg-accent/10 text-accent'
                              : 'border-border-subtle bg-app text-text-primary'
                          }`}
                        >
                          {isMemberOwner && <Crown className="h-3 w-3" />}
                          {ROLE_LABELS[member.role]}
                        </span>
                      )}
                    </td>
                    <td className="px-5 py-3">
                      <div className="flex items-center justify-end gap-2">
                        {isOwner && !isSelf && (
                          <button
                            type="button"
                            disabled={busy}
                            onClick={() => void handleTransferOwner(member.userId, member.name)}
                            className="inline-flex items-center gap-1 rounded-md border border-border-subtle bg-surface px-2.5 py-1 text-[11px] font-medium text-text-primary hover:border-accent hover:text-accent disabled:opacity-50 cursor-pointer"
                          >
                            <Crown className="h-3 w-3" />
                            Transferir Owner
                          </button>
                        )}

                        {isSelf ? (
                          <button
                            type="button"
                            disabled={busy}
                            onClick={() => void handleRemoveMember(member.userId, member.name, true)}
                            className="inline-flex items-center gap-1 rounded-md border border-red-300 px-2.5 py-1 text-[11px] font-medium text-red-700 hover:bg-red-50 disabled:opacity-50 dark:border-red-900/70 dark:text-red-300 dark:hover:bg-red-950/30 cursor-pointer"
                          >
                            <LogOut className="h-3 w-3" />
                            Salir
                          </button>
                        ) : canManage && !isMemberOwner ? (
                          <button
                            type="button"
                            disabled={busy}
                            onClick={() => void handleRemoveMember(member.userId, member.name, false)}
                            className="inline-flex items-center gap-1 rounded-md border border-red-300 px-2.5 py-1 text-[11px] font-medium text-red-700 hover:bg-red-50 disabled:opacity-50 dark:border-red-900/70 dark:text-red-300 dark:hover:bg-red-950/30 cursor-pointer"
                          >
                            <UserMinus className="h-3 w-3" />
                            Expulsar
                          </button>
                        ) : null}
                      </div>
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      </section>

      {/* Panel de invitaciones (OWNER / SM) */}
      {canManage && (
        <div className="grid grid-cols-1 gap-5 lg:grid-cols-2">
          {/* Invitaciones por código */}
          <section className="rounded-lg border border-border-subtle bg-surface p-5 space-y-4">
            <div className="flex items-center gap-2">
              <KeyRound className="h-4 w-4 text-accent" />
              <h2 className="text-sm font-semibold text-text-primary">Invitaciones por código</h2>
            </div>

            <form onSubmit={handleCreateCode} className="flex flex-wrap items-end gap-2">
              <div className="flex-1 min-w-[120px]">
                <label htmlFor="inv-code-role" className="block text-[11px] font-medium text-text-secondary">
                  Rol asignado
                </label>
                <select
                  id="inv-code-role"
                  value={codeRole}
                  onChange={(e) => setCodeRole(e.target.value as TeamRole)}
                  className="mt-1 w-full rounded-md border border-border-subtle bg-app px-2.5 py-1.5 text-xs text-text-primary outline-none focus:border-accent"
                >
                  {ASSIGNABLE_ROLES.map((r) => (
                    <option key={r} value={r}>
                      {ROLE_LABELS[r]}
                    </option>
                  ))}
                </select>
              </div>
              <div className="w-28">
                <label htmlFor="inv-code-max" className="block text-[11px] font-medium text-text-secondary">
                  Máx. usos
                </label>
                <input
                  id="inv-code-max"
                  type="number"
                  min={1}
                  value={codeMaxUses}
                  onChange={(e) => setCodeMaxUses(e.target.value)}
                  placeholder="Ilimitado"
                  className="mt-1 w-full rounded-md border border-border-subtle bg-app px-2.5 py-1.5 text-xs text-text-primary outline-none focus:border-accent"
                />
              </div>
              <button
                type="submit"
                disabled={creatingCode}
                className="inline-flex items-center gap-1.5 rounded-md bg-accent px-3 py-2 text-xs font-medium text-white hover:bg-accent-hover disabled:opacity-60 cursor-pointer"
              >
                {creatingCode && <Loader2 className="h-3.5 w-3.5 animate-spin" />}
                Generar código
              </button>
            </form>

            <div className="space-y-2">
              {codeInvitations.length === 0 ? (
                <p className="text-xs text-text-secondary">No hay códigos activos.</p>
              ) : (
                codeInvitations.map((inv) => (
                  <div
                    key={inv.id}
                    className="flex flex-wrap items-center justify-between gap-2 rounded-md border border-border-subtle bg-app px-3 py-2.5"
                  >
                    <div>
                      <p className="font-mono text-sm font-semibold tracking-wider text-text-primary">
                        {inv.code}
                      </p>
                      <p className="text-[11px] text-text-secondary">
                        Rol: {ROLE_LABELS[inv.role]} · Usos: {inv.usedCount ?? 0}
                        {inv.maxUses ? ` / ${inv.maxUses}` : ''}
                      </p>
                    </div>
                    <div className="flex items-center gap-1.5">
                      {inv.code && (
                        <button
                          type="button"
                          onClick={() => void handleCopy(inv.code!)}
                          title="Copiar código"
                          aria-label="Copiar código"
                          className="inline-flex h-8 w-8 items-center justify-center rounded-md border border-border-subtle bg-surface text-text-secondary hover:text-text-primary cursor-pointer"
                        >
                          <Copy className="h-3.5 w-3.5" />
                        </button>
                      )}
                      <button
                        type="button"
                        disabled={regeneratingId === inv.id}
                        onClick={() => void handleRegenerateCode(inv)}
                        title="Regenerar código"
                        aria-label="Regenerar código"
                        className="inline-flex h-8 w-8 items-center justify-center rounded-md border border-border-subtle bg-surface text-text-secondary hover:text-accent disabled:opacity-50 cursor-pointer"
                      >
                        {regeneratingId === inv.id ? (
                          <Loader2 className="h-3.5 w-3.5 animate-spin" />
                        ) : (
                          <RefreshCw className="h-3.5 w-3.5" />
                        )}
                      </button>
                      <button
                        type="button"
                        disabled={revokingId === inv.id}
                        onClick={() => void handleRevoke(inv.id)}
                        title="Revocar código"
                        aria-label="Revocar código"
                        className="inline-flex h-8 w-8 items-center justify-center rounded-md border border-border-subtle bg-surface text-text-secondary hover:text-red-600 disabled:opacity-50 cursor-pointer"
                      >
                        <Trash2 className="h-3.5 w-3.5" />
                      </button>
                    </div>
                  </div>
                ))
              )}
            </div>
          </section>

          {/* Invitaciones por email */}
          <section className="rounded-lg border border-border-subtle bg-surface p-5 space-y-4">
            <div className="flex items-center gap-2">
              <Mail className="h-4 w-4 text-accent" />
              <h2 className="text-sm font-semibold text-text-primary">Invitaciones por email</h2>
            </div>

            <form onSubmit={handleCreateEmailInvite} className="flex flex-wrap items-end gap-2">
              <div className="flex-1 min-w-[180px]">
                <label htmlFor="inv-email" className="block text-[11px] font-medium text-text-secondary">
                  Correo electrónico
                </label>
                <input
                  id="inv-email"
                  type="email"
                  required
                  value={targetEmail}
                  onChange={(e) => setTargetEmail(e.target.value)}
                  placeholder="companero@empresa.com"
                  className="mt-1 w-full rounded-md border border-border-subtle bg-app px-2.5 py-1.5 text-xs text-text-primary outline-none focus:border-accent"
                />
              </div>
              <div className="w-32">
                <label htmlFor="inv-email-role" className="block text-[11px] font-medium text-text-secondary">
                  Rol
                </label>
                <select
                  id="inv-email-role"
                  value={emailRole}
                  onChange={(e) => setEmailRole(e.target.value as TeamRole)}
                  className="mt-1 w-full rounded-md border border-border-subtle bg-app px-2.5 py-1.5 text-xs text-text-primary outline-none focus:border-accent"
                >
                  {ASSIGNABLE_ROLES.map((r) => (
                    <option key={r} value={r}>
                      {ROLE_LABELS[r]}
                    </option>
                  ))}
                </select>
              </div>
              <button
                type="submit"
                disabled={creatingEmail || !targetEmail.trim()}
                className="inline-flex items-center gap-1.5 rounded-md bg-accent px-3 py-2 text-xs font-medium text-white hover:bg-accent-hover disabled:opacity-60 cursor-pointer"
              >
                {creatingEmail && <Loader2 className="h-3.5 w-3.5 animate-spin" />}
                Invitar
              </button>
            </form>

            <div className="space-y-2">
              {emailInvitations.length === 0 ? (
                <p className="text-xs text-text-secondary">No hay invitaciones por email pendientes.</p>
              ) : (
                emailInvitations.map((inv) => (
                  <div
                    key={inv.id}
                    className="flex items-center justify-between gap-2 rounded-md border border-border-subtle bg-app px-3 py-2.5"
                  >
                    <div className="min-w-0">
                      <p className="truncate text-xs font-medium text-text-primary">
                        {inv.targetEmail}
                      </p>
                      <p className="text-[11px] text-text-secondary">
                        Rol: {ROLE_LABELS[inv.role]}
                      </p>
                    </div>
                    <button
                      type="button"
                      disabled={revokingId === inv.id}
                      onClick={() => void handleRevoke(inv.id)}
                      className="inline-flex items-center gap-1 rounded-md border border-border-subtle bg-surface px-2.5 py-1 text-[11px] font-medium text-text-secondary hover:text-red-600 disabled:opacity-50 cursor-pointer"
                    >
                      <Trash2 className="h-3 w-3" />
                      Revocar
                    </button>
                  </div>
                ))
              )}
            </div>
          </section>
        </div>
      )}

      {/* Zona de peligro (OWNER) */}
      {isOwner && (
        <section className="rounded-lg border border-red-200 bg-surface p-5 dark:border-red-900/60">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div>
              <h2 className="text-sm font-semibold text-red-700 dark:text-red-400">
                Eliminar equipo
              </h2>
              <p className="mt-0.5 text-xs text-text-secondary">
                Elimina permanentemente el equipo «{selectedTeam.name}», sus proyectos y tareas.
              </p>
            </div>
            <button
              type="button"
              disabled={deletingTeam}
              onClick={() => void handleDeleteTeam()}
              className="inline-flex items-center gap-1.5 rounded-md border border-red-300 bg-red-50 px-3.5 py-2 text-xs font-medium text-red-800 hover:bg-red-100 disabled:opacity-60 dark:border-red-900/70 dark:bg-red-950/30 dark:text-red-200 dark:hover:bg-red-950/50 cursor-pointer"
            >
              {deletingTeam ? (
                <Loader2 className="h-3.5 w-3.5 animate-spin" />
              ) : (
                <Trash2 className="h-3.5 w-3.5" />
              )}
              Eliminar equipo
            </button>
          </div>
        </section>
      )}
    </div>
  );
}
