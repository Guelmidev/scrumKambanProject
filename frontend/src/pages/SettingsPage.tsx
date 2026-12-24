import { useEffect, useRef, useState, type ChangeEvent, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import {
  Copy,
  Download,
  ExternalLink,
  Eye,
  EyeOff,
  FlaskConical,
  GitCommitHorizontal,
  Image as ImageIcon,
  Loader2,
  MessageCircle,
  Send,
  Settings as SettingsIcon,
  Trash2,
  Upload,
} from 'lucide-react';
import { projectApi, userApi } from '../api/endpoints';
import { useAuth } from '../context/AuthContext';
import { useWorkspace } from '../context/WorkspaceContext';
import { useToast } from '../components/ToastProvider';
import { useI18n } from '../i18n/I18nContext';
import { Avatar } from '../components/Avatar';
import {
  formatLocalDateTime,
  METHODOLOGY_LABELS,
  canManageItems,
} from '../utils/methodology';
import type { ApprovalMode, GitHubDeliveryRow, GitHubDryRunResult, Methodology } from '../types/api';

const METHODOLOGIES: Methodology[] = ['SCRUM', 'KANBAN', 'SIMPLE'];

export function SettingsPage() {
  const { user, refreshUser } = useAuth();
  const { t } = useI18n();
  const {
    selectedTeam,
    selectedProject,
    loadingProject,
    refreshProject,
    refreshTeams,
    updateSelectedProject,
    openModal,
  } = useWorkspace();
  const { showError, showSuccess } = useToast();

  const [avatarBusy, setAvatarBusy] = useState(false);
  const [logoBusy, setLogoBusy] = useState(false);
  const [bannerBusy, setBannerBusy] = useState(false);
  const avatarInputRef = useRef<HTMLInputElement>(null);
  const logoInputRef = useRef<HTMLInputElement>(null);
  const bannerInputRef = useRef<HTMLInputElement>(null);

  // GitHub diagnostics & dry-run tester
  const [deliveries, setDeliveries] = useState<GitHubDeliveryRow[]>([]);
  const [loadingDeliveries, setLoadingDeliveries] = useState(false);
  const [dryRunMsg, setDryRunMsg] = useState('feat: login oauth con google');
  const [dryRunResult, setDryRunResult] = useState<GitHubDryRunResult | null>(null);
  const [dryRunning, setDryRunning] = useState(false);

  const [methodology, setMethodology] = useState<Methodology>('SCRUM');
  const [wipInProgressLimit, setWipInProgressLimit] = useState('3');
  const [wipReviewLimit, setWipReviewLimit] = useState('3');
  const [simpleUseInReview, setSimpleUseInReview] = useState(false);
  const [approvalMode, setApprovalMode] = useState<ApprovalMode>('PO_SM');
  const [autoMoveToReviewOnPush, setAutoMoveToReviewOnPush] = useState(true);
  const [githubRepoUrl, setGithubRepoUrl] = useState('');
  const [githubWebhookSecret, setGithubWebhookSecret] = useState('');
  const [chatWebhookUrl, setChatWebhookUrl] = useState('');
  const [testingChatWebhook, setTestingChatWebhook] = useState(false);
  const [showSecret, setShowSecret] = useState(false);
  const [saving, setSaving] = useState(false);

  const [exporting, setExporting] = useState<'json' | 'csv' | null>(null);
  const [importing, setImporting] = useState(false);
  const [importSummary, setImportSummary] = useState<string | null>(null);
  const fileInputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    if (!selectedProject) return;
    setMethodology(selectedProject.methodology);
    setWipInProgressLimit(String(selectedProject.wipInProgressLimit ?? 3));
    setWipReviewLimit(String(selectedProject.wipReviewLimit ?? 3));
    setSimpleUseInReview(Boolean(selectedProject.simpleUseInReview));
    setApprovalMode(selectedProject.approvalMode ?? 'PO_SM');
    setAutoMoveToReviewOnPush(Boolean(selectedProject.autoMoveToReviewOnPush ?? true));
    setGithubRepoUrl(selectedProject.githubRepoUrl ?? '');
    setGithubWebhookSecret('');
    setChatWebhookUrl(selectedProject.chatWebhookUrl ?? '');
    setDryRunResult(null);
    setImportSummary(null);

    let active = true;
    setLoadingDeliveries(true);
    projectApi
      .listGitHubDeliveries(selectedProject.id)
      .then((rows) => {
        if (active) setDeliveries(rows);
      })
      .catch(() => {
        if (active) setDeliveries([]);
      })
      .finally(() => {
        if (active) setLoadingDeliveries(false);
      });
    return () => {
      active = false;
    };
  }, [selectedProject]);

  if (loadingProject) {
    return (
      <div className="flex flex-1 items-center justify-center p-10 text-sm text-text-secondary">
        <Loader2 className="mr-2 h-4 w-4 animate-spin text-accent" />
        {t('settings.loading')}
      </div>
    );
  }

  if (!selectedProject) {
    return (
      <div className="flex flex-1 items-center justify-center p-6">
        <div className="w-full max-w-md rounded-lg border border-border-subtle bg-surface p-6 text-center">
          <h1 className="text-base font-semibold">{t('settings.noProjectTitle')}</h1>
          <p className="mt-2 text-sm text-text-secondary">
            {t('settings.noProjectSubtitle')}
          </p>
          <div className="mt-5 flex justify-center gap-2">
            <Link
              to="/"
              className="rounded-md border border-border-subtle bg-surface px-3.5 py-2 text-sm font-medium text-text-primary hover:bg-app"
            >
              {t('common.backHome')}
            </Link>
            <button
              type="button"
              onClick={() => openModal(selectedTeam ? 'project' : 'team')}
              className="rounded-md bg-accent px-3.5 py-2 text-sm font-medium text-white hover:bg-accent-hover cursor-pointer"
            >
              {selectedTeam ? t('settings.createProject') : t('settings.createTeam')}
            </button>
          </div>
        </div>
      </div>
    );
  }

  const canEdit = canManageItems(selectedProject.myRole);
  const apiBaseUrl = (import.meta.env.VITE_API_URL as string | undefined)?.replace(/\/+$/, '') || window.location.origin;
  const webhookUrl = `${apiBaseUrl}/api/webhooks/github/${selectedProject.id}`;

  const handleSave = async (e: FormEvent) => {
    e.preventDefault();
    if (!canEdit) return;
    const wipProg = Number(wipInProgressLimit);
    const wipRev = Number(wipReviewLimit);
    if (
      methodology !== 'SIMPLE' &&
      (!Number.isInteger(wipProg) || wipProg < 1 || !Number.isInteger(wipRev) || wipRev < 1)
    ) {
      showError(new Error(t('settings.wipValidationError')));
      return;
    }
    setSaving(true);
    try {
      const updated = await projectApi.updateSettings(selectedProject.id, {
        methodology,
        wipInProgressLimit: methodology !== 'SIMPLE' ? wipProg : undefined,
        wipReviewLimit: methodology !== 'SIMPLE' ? wipRev : undefined,
        simpleUseInReview,
        approvalMode,
        autoMoveToReviewOnPush,
        githubRepoUrl: githubRepoUrl.trim(),
        githubWebhookSecret: githubWebhookSecret.trim() || undefined,
        chatWebhookUrl: chatWebhookUrl.trim(),
      });
      updateSelectedProject(updated);
      await Promise.all([refreshTeams(selectedTeam?.id, updated.id), refreshProject()]);
      setGithubWebhookSecret('');
      showSuccess(t('settings.savedToast'));
    } catch (err) {
      showError(err, t('settings.saveError'));
    } finally {
      setSaving(false);
    }
  };

  const handleExport = async (format: 'json' | 'csv') => {
    setExporting(format);
    try {
      const { blob, filename } = await projectApi.exportProject(selectedProject.id, format);
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = filename;
      document.body.appendChild(a);
      a.click();
      a.remove();
      URL.revokeObjectURL(url);
      showSuccess(t('settings.exportToast', { format: format.toUpperCase() }));
    } catch (err) {
      showError(err, t('settings.exportError', { format: format.toUpperCase() }));
    } finally {
      setExporting(null);
    }
  };

  const handleImportFile = async (e: ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    setImporting(true);
    setImportSummary(null);
    try {
      const text = await file.text();
      const isCsv = file.name.toLowerCase().endsWith('.csv') || file.type.includes('csv');
      const contentType = isCsv ? 'text/csv' : 'application/json';
      const result = await projectApi.importProject(selectedProject.id, contentType, text);
      setImportSummary(t('settings.importSummary', { count: result.importedCount, file: file.name }));
      showSuccess(t('settings.importToast', { count: result.importedCount }));
    } catch (err) {
      showError(err, t('settings.importError'));
    } finally {
      setImporting(false);
      if (fileInputRef.current) fileInputRef.current.value = '';
    }
  };

  const handleCopyWebhook = async () => {
    try {
      await navigator.clipboard.writeText(webhookUrl);
      showSuccess(t('settings.webhookCopied'));
    } catch {
      showError(new Error(t('settings.webhookCopyError')));
    }
  };

  const handleAvatarUpload = async (e: ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    setAvatarBusy(true);
    try {
      await userApi.uploadAvatar(file);
      await refreshUser();
      await refreshTeams(selectedTeam?.id, selectedProject.id);
      showSuccess(t('settings.avatarUpdated'));
    } catch (err) {
      showError(err, t('settings.avatarUploadError'));
    } finally {
      setAvatarBusy(false);
      e.target.value = '';
    }
  };

  const handleAvatarDelete = async () => {
    setAvatarBusy(true);
    try {
      await userApi.deleteAvatar();
      await refreshUser();
      await refreshTeams(selectedTeam?.id, selectedProject.id);
      showSuccess(t('settings.avatarDeleted'));
    } catch (err) {
      showError(err, t('settings.avatarDeleteError'));
    } finally {
      setAvatarBusy(false);
    }
  };

  const handleProjectImageUpload = async (kind: 'logo' | 'banner', e: ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const setBusy = kind === 'logo' ? setLogoBusy : setBannerBusy;
    setBusy(true);
    try {
      const updated =
        kind === 'logo'
          ? await projectApi.uploadLogo(selectedProject.id, file)
          : await projectApi.uploadBanner(selectedProject.id, file);
      updateSelectedProject(updated);
      await refreshTeams(selectedTeam?.id, updated.id);
      showSuccess(kind === 'logo' ? t('settings.logoUpdated') : t('settings.bannerUpdated'));
    } catch (err) {
      showError(err, t('settings.imageUploadError', { kind }));
    } finally {
      setBusy(false);
      e.target.value = '';
    }
  };

  const handleProjectImageDelete = async (kind: 'logo' | 'banner') => {
    const setBusy = kind === 'logo' ? setLogoBusy : setBannerBusy;
    setBusy(true);
    try {
      const updated =
        kind === 'logo'
          ? await projectApi.deleteLogo(selectedProject.id)
          : await projectApi.deleteBanner(selectedProject.id);
      updateSelectedProject(updated);
      await refreshTeams(selectedTeam?.id, updated.id);
      showSuccess(kind === 'logo' ? t('settings.logoDeleted') : t('settings.bannerDeleted'));
    } catch (err) {
      showError(err, t('settings.imageDeleteError', { kind }));
    } finally {
      setBusy(false);
    }
  };

  const handleDryRun = async () => {
    if (!dryRunMsg.trim()) return;
    setDryRunning(true);
    try {
      const result = await projectApi.dryRunGitHubMatch(selectedProject.id, dryRunMsg.trim());
      setDryRunResult(result);
    } catch (err) {
      showError(err, t('settings.dryRunError'));
    } finally {
      setDryRunning(false);
    }
  };

  const handleTestChatWebhook = async () => {
    setTestingChatWebhook(true);
    try {
      const res = await projectApi.testChatWebhook(selectedProject.id);
      if (res.delivered) {
        showSuccess(t('settings.testWebhookOk', { status: res.httpStatus }));
      } else {
        showError(new Error(t('settings.testWebhookBadStatus', { status: res.httpStatus })));
      }
    } catch (err) {
      showError(err, t('settings.testWebhookError'));
    } finally {
      setTestingChatWebhook(false);
    }
  };

  return (
    <div className="mx-auto w-full max-w-4xl px-5 py-6 space-y-6">
      <div>
        <div className="flex items-center gap-2">
          <SettingsIcon className="h-5 w-5 text-accent" />
          <h1 className="text-lg font-semibold tracking-tight">{t('settings.title')}</h1>
        </div>
        <p className="mt-1 text-xs text-text-secondary">
          {t('settings.subtitle')}{' '}
          <strong className="text-text-primary">{selectedProject.name}</strong>.
        </p>
      </div>

      {!canEdit && (
        <div className="rounded-lg border border-border-subtle bg-surface px-4 py-3 text-xs text-text-secondary">
          {t('settings.readOnlyNotice', { role: selectedProject.myRole })}
        </div>
      )}

      {/* Formulario principal de ajustes */}
      <form onSubmit={handleSave} className="space-y-5">
        <section className="rounded-lg border border-border-subtle bg-surface p-5 space-y-4">
          <h2 className="text-sm font-semibold text-text-primary">{t('settings.methodologySection')}</h2>

          <div className="grid grid-cols-1 gap-3 sm:grid-cols-3">
            {METHODOLOGIES.map((m) => (
              <button
                key={m}
                type="button"
                disabled={!canEdit}
                onClick={() => setMethodology(m)}
                className={`rounded-md border p-3 text-left transition-colors cursor-pointer disabled:opacity-60 ${
                  methodology === m
                    ? 'border-accent bg-accent/10'
                    : 'border-border-subtle bg-app hover:border-text-secondary'
                }`}
              >
                <p className="text-xs font-semibold text-text-primary">{METHODOLOGY_LABELS[m]}</p>
                <p className="mt-0.5 text-[11px] text-text-secondary">
                  {m === 'SCRUM'
                    ? t('settings.methScrumDesc')
                    : m === 'KANBAN'
                    ? t('settings.methKanbanDesc')
                    : t('settings.methSimpleDesc')}
                </p>
              </button>
            ))}
          </div>

          {methodology !== 'SIMPLE' && (
            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
              <div>
                <label
                  htmlFor="wip-progress"
                  className="block text-xs font-medium text-text-secondary"
                >
                  {t('settings.wipInProgress')}
                </label>
                <input
                  id="wip-progress"
                  type="number"
                  min={1}
                  disabled={!canEdit}
                  value={wipInProgressLimit}
                  onChange={(e) => setWipInProgressLimit(e.target.value)}
                  className="mt-1 w-full rounded-md border border-border-subtle bg-app px-3 py-2 text-sm tabular-nums text-text-primary outline-none focus:border-accent disabled:opacity-60"
                />
              </div>
              <div>
                <label
                  htmlFor="wip-review"
                  className="block text-xs font-medium text-text-secondary"
                >
                  {t('settings.wipInReview')}
                </label>
                <input
                  id="wip-review"
                  type="number"
                  min={1}
                  disabled={!canEdit}
                  value={wipReviewLimit}
                  onChange={(e) => setWipReviewLimit(e.target.value)}
                  className="mt-1 w-full rounded-md border border-border-subtle bg-app px-3 py-2 text-sm tabular-nums text-text-primary outline-none focus:border-accent disabled:opacity-60"
                />
              </div>
            </div>
          )}

          {methodology === 'SIMPLE' && (
            <label className="flex cursor-pointer items-center gap-2.5 text-xs text-text-primary">
              <input
                type="checkbox"
                disabled={!canEdit}
                checked={simpleUseInReview}
                onChange={(e) => setSimpleUseInReview(e.target.checked)}
                className="h-4 w-4 accent-accent"
              />
              {t('settings.simpleUseInReview')}
            </label>
          )}

          <div>
            <label htmlFor="approval-mode" className="block text-xs font-medium text-text-secondary">
              {t('settings.approvalModeLabel')}
            </label>
            <select
              id="approval-mode"
              disabled={!canEdit}
              value={approvalMode}
              onChange={(e) => setApprovalMode(e.target.value as ApprovalMode)}
              className="mt-1 w-full rounded-md border border-border-subtle bg-app px-3 py-2 text-xs text-text-primary outline-none focus:border-accent disabled:opacity-60"
            >
              <option value="PO_SM">{t('settings.approvalPoSm')}</option>
              <option value="PEER_REVIEW">{t('settings.approvalPeer')}</option>
            </select>
          </div>
        </section>

        <section className="rounded-lg border border-border-subtle bg-surface p-5 space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <h2 className="text-sm font-semibold text-text-primary">{t('settings.githubSection')}</h2>
            <span
              className={`rounded border px-2 py-0.5 text-[10px] font-medium ${
                selectedProject.githubWebhookConfigured
                  ? 'border-emerald-200 bg-emerald-50 text-emerald-700 dark:border-emerald-900/70 dark:bg-emerald-950/40 dark:text-emerald-300'
                  : 'border-border-subtle bg-app text-text-secondary'
              }`}
            >
              {selectedProject.githubWebhookConfigured ? t('settings.webhookConfigured') : t('settings.webhookMissing')}
            </span>
          </div>

          <label className="flex cursor-pointer items-center gap-2.5 text-xs text-text-primary">
            <input
              type="checkbox"
              disabled={!canEdit}
              checked={autoMoveToReviewOnPush}
              onChange={(e) => setAutoMoveToReviewOnPush(e.target.checked)}
              className="h-4 w-4 accent-accent"
            />
            {t('settings.autoMoveReview')}
          </label>

          <div>
            <label htmlFor="gh-repo" className="block text-xs font-medium text-text-secondary">
              {t('settings.ghRepoLabel')}
            </label>
            <input
              id="gh-repo"
              type="url"
              disabled={!canEdit}
              value={githubRepoUrl}
              onChange={(e) => setGithubRepoUrl(e.target.value)}
              placeholder="https://github.com/org/repo"
              className="mt-1 w-full rounded-md border border-border-subtle bg-app px-3 py-2 text-sm text-text-primary outline-none focus:border-accent disabled:opacity-60"
            />
          </div>

          <div>
            <label htmlFor="gh-secret" className="block text-xs font-medium text-text-secondary">
              {t('settings.ghSecretLabel')}
            </label>
            <div className="mt-1 flex gap-2">
              <div className="relative flex-1">
                <input
                  id="gh-secret"
                  type={showSecret ? 'text' : 'password'}
                  disabled={!canEdit}
                  value={githubWebhookSecret}
                  onChange={(e) => setGithubWebhookSecret(e.target.value)}
                  placeholder={selectedProject.githubWebhookConfigured ? '••••••••••••' : t('settings.ghSecretPlaceholder')}
                  className="w-full rounded-md border border-border-subtle bg-app px-3 py-2 pr-9 text-sm text-text-primary outline-none focus:border-accent disabled:opacity-60"
                />
                <button
                  type="button"
                  onClick={() => setShowSecret((prev) => !prev)}
                  aria-label={showSecret ? t('settings.hideSecretAria') : t('settings.showSecretAria')}
                  className="absolute right-2 top-1/2 -translate-y-1/2 text-text-secondary hover:text-text-primary cursor-pointer"
                >
                  {showSecret ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
                </button>
              </div>
            </div>
          </div>

          <div>
            <span className="block text-xs font-medium text-text-secondary">{t('settings.webhookUrlLabel')}</span>
            <div className="mt-1 flex items-center gap-2">
              <code className="min-w-0 flex-1 truncate rounded-md border border-border-subtle bg-app px-3 py-2 text-xs text-text-primary">
                {webhookUrl}
              </code>
              <button
                type="button"
                onClick={() => void handleCopyWebhook()}
                className="inline-flex shrink-0 items-center gap-1.5 rounded-md border border-border-subtle bg-surface px-3 py-2 text-xs font-medium text-text-primary hover:bg-app cursor-pointer"
              >
                <Copy className="h-3.5 w-3.5" />
                {t('common.copy')}
              </button>
            </div>
            <p className="mt-1.5 text-[11px] text-text-secondary">
              {t('settings.webhookHelp')}
            </p>
          </div>
        </section>

        <section className="rounded-lg border border-border-subtle bg-surface p-5 space-y-3">
          <div className="flex items-center gap-2">
            <MessageCircle className="h-4 w-4 text-accent" />
            <h2 className="text-sm font-semibold text-text-primary">{t('settings.externalChatTitle')}</h2>
          </div>
          <p className="text-xs text-text-secondary">
            {t('settings.externalChatDesc')}
          </p>
          <div className="flex flex-wrap gap-2">
            <input
              type="url"
              disabled={!canEdit}
              value={chatWebhookUrl}
              onChange={(e) => setChatWebhookUrl(e.target.value)}
              placeholder="https://hooks.slack.com/services/... · https://...webhook.office.com/..."
              className="min-w-[220px] flex-1 rounded-md border border-border-subtle bg-app px-3 py-2 text-xs text-text-primary outline-none focus:border-accent disabled:opacity-60"
            />
            {canEdit && selectedProject.chatWebhookUrl && (
              <button
                type="button"
                disabled={testingChatWebhook}
                onClick={() => void handleTestChatWebhook()}
                className="inline-flex items-center gap-1.5 rounded-md border border-border-subtle bg-app px-3 py-2 text-xs font-medium text-text-primary hover:border-accent disabled:opacity-50 cursor-pointer"
              >
                {testingChatWebhook ? <Loader2 className="h-3.5 w-3.5 animate-spin" /> : <Send className="h-3.5 w-3.5" />}
                {t('settings.testBtn')}
              </button>
            )}
          </div>
        </section>

        {canEdit && (
          <div className="flex justify-end">
            <button
              type="submit"
              disabled={saving}
              className="inline-flex items-center gap-2 rounded-md bg-accent px-4 py-2 text-sm font-medium text-white hover:bg-accent-hover disabled:opacity-60 cursor-pointer"
            >
              {saving && <Loader2 className="h-4 w-4 animate-spin" />}
              {t('settings.saveBtn')}
            </button>
          </div>
        )}
      </form>

      {/* Identidad visual: avatar personal + logo/banner del proyecto */}
      <section className="rounded-lg border border-border-subtle bg-surface p-5 space-y-5">
        <div className="flex items-center gap-2">
          <ImageIcon className="h-4 w-4 text-accent" />
          <h2 className="text-sm font-semibold text-text-primary">{t('settings.mediaTitle')}</h2>
        </div>

        <div className="grid grid-cols-1 gap-5 md:grid-cols-2">
          <div className="flex items-center gap-4 rounded-md border border-border-subtle bg-app/60 p-3.5">
            <Avatar name={user?.name} src={user?.avatarUrl} size="lg" />
            <div className="min-w-0 flex-1 space-y-1.5">
              <p className="text-xs font-semibold text-text-primary">{t('settings.yourAvatar')}</p>
              <div className="flex flex-wrap gap-1.5">
                <input
                  ref={avatarInputRef}
                  type="file"
                  accept="image/png,image/jpeg,image/webp,image/gif"
                  className="hidden"
                  onChange={(e) => void handleAvatarUpload(e)}
                />
                <button
                  type="button"
                  disabled={avatarBusy}
                  onClick={() => avatarInputRef.current?.click()}
                  className="inline-flex items-center gap-1 rounded border border-border-subtle bg-surface px-2.5 py-1 text-[11px] font-medium text-text-primary hover:border-accent disabled:opacity-50 cursor-pointer"
                >
                  {avatarBusy ? <Loader2 className="h-3 w-3 animate-spin" /> : <Upload className="h-3 w-3" />}
                  {t('settings.uploadAvatar')}
                </button>
                {user?.avatarUrl && (
                  <button
                    type="button"
                    disabled={avatarBusy}
                    onClick={() => void handleAvatarDelete()}
                    className="inline-flex items-center gap-1 rounded border border-border-subtle bg-surface px-2 py-1 text-[11px] text-red-600 hover:bg-red-50 dark:text-red-400 cursor-pointer"
                  >
                    <Trash2 className="h-3 w-3" />
                    {t('settings.remove')}
                  </button>
                )}
              </div>
            </div>
          </div>

          <div className="flex items-center gap-4 rounded-md border border-border-subtle bg-app/60 p-3.5">
            {selectedProject.logoUrl ? (
              <img
                src={selectedProject.logoUrl}
                alt={`Logo ${selectedProject.name}`}
                className="h-12 w-12 shrink-0 rounded-lg border border-border-subtle object-cover"
              />
            ) : (
              <div className="flex h-12 w-12 shrink-0 items-center justify-center rounded-lg border border-border-subtle bg-surface font-mono text-xs font-semibold text-accent">
                {selectedProject.projectKey}
              </div>
            )}
            <div className="min-w-0 flex-1 space-y-1.5">
              <p className="text-xs font-semibold text-text-primary">{t('settings.projectLogo')}</p>
              <div className="flex flex-wrap gap-1.5">
                <input
                  ref={logoInputRef}
                  type="file"
                  accept="image/png,image/jpeg,image/webp,image/gif"
                  className="hidden"
                  onChange={(e) => void handleProjectImageUpload('logo', e)}
                />
                <button
                  type="button"
                  disabled={!canEdit || logoBusy}
                  onClick={() => logoInputRef.current?.click()}
                  className="inline-flex items-center gap-1 rounded border border-border-subtle bg-surface px-2.5 py-1 text-[11px] font-medium text-text-primary hover:border-accent disabled:opacity-50 cursor-pointer"
                >
                  {logoBusy ? <Loader2 className="h-3 w-3 animate-spin" /> : <Upload className="h-3 w-3" />}
                  {t('settings.uploadLogo')}
                </button>
                {selectedProject.logoUrl && canEdit && (
                  <button
                    type="button"
                    disabled={logoBusy}
                    onClick={() => void handleProjectImageDelete('logo')}
                    className="inline-flex items-center gap-1 rounded border border-border-subtle bg-surface px-2 py-1 text-[11px] text-red-600 hover:bg-red-50 dark:text-red-400 cursor-pointer"
                  >
                    <Trash2 className="h-3 w-3" />
                  </button>
                )}
              </div>
            </div>
          </div>
        </div>

        <div className="rounded-md border border-border-subtle bg-app/60 p-3.5 space-y-2.5">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <p className="text-xs font-semibold text-text-primary">{t('settings.projectBanner')}</p>
            <div className="flex items-center gap-1.5">
              <input
                ref={bannerInputRef}
                type="file"
                accept="image/png,image/jpeg,image/webp,image/gif"
                className="hidden"
                onChange={(e) => void handleProjectImageUpload('banner', e)}
              />
              <button
                type="button"
                disabled={!canEdit || bannerBusy}
                onClick={() => bannerInputRef.current?.click()}
                className="inline-flex items-center gap-1 rounded border border-border-subtle bg-surface px-2.5 py-1 text-[11px] font-medium text-text-primary hover:border-accent disabled:opacity-50 cursor-pointer"
              >
                {bannerBusy ? <Loader2 className="h-3 w-3 animate-spin" /> : <Upload className="h-3 w-3" />}
                {t('settings.uploadBanner')}
              </button>
              {selectedProject.bannerUrl && canEdit && (
                <button
                  type="button"
                  disabled={bannerBusy}
                  onClick={() => void handleProjectImageDelete('banner')}
                  className="inline-flex items-center gap-1 rounded border border-border-subtle bg-surface px-2 py-1 text-[11px] text-red-600 hover:bg-red-50 dark:text-red-400 cursor-pointer"
                >
                  <Trash2 className="h-3 w-3" />
                  {t('settings.remove')}
                </button>
              )}
            </div>
          </div>
          {selectedProject.bannerUrl && (
            <img
              src={selectedProject.bannerUrl}
              alt={`Banner ${selectedProject.name}`}
              className="h-24 w-full rounded-md border border-border-subtle object-cover"
            />
          )}
        </div>
      </section>

      {/* Diagnóstico y simulador GitHub (dry-run) */}
      <section className="rounded-lg border border-border-subtle bg-surface p-5 space-y-4">
        <div className="flex items-center gap-2">
          <FlaskConical className="h-4 w-4 text-accent" />
          <h2 className="text-sm font-semibold text-text-primary">{t('settings.dryRunTitle')}</h2>
        </div>
        <p className="text-xs text-text-secondary">
          {t('settings.dryRunDesc')}
        </p>

        <div className="flex flex-wrap gap-2">
          <input
            type="text"
            disabled={!canEdit}
            value={dryRunMsg}
            onChange={(e) => setDryRunMsg(e.target.value)}
            onKeyDown={(e) => {
              if (e.key === 'Enter' && canEdit) {
                e.preventDefault();
                void handleDryRun();
              }
            }}
            placeholder={t('settings.dryRunPlaceholder')}
            className="min-w-[220px] flex-1 rounded-md border border-border-subtle bg-app px-3 py-2 text-xs text-text-primary outline-none focus:border-accent disabled:opacity-60"
          />
          <button
            type="button"
            disabled={!canEdit || dryRunning || !dryRunMsg.trim()}
            onClick={() => void handleDryRun()}
            className="inline-flex items-center gap-1.5 rounded-md bg-accent px-3.5 py-2 text-xs font-medium text-white hover:bg-accent-hover disabled:opacity-50 cursor-pointer"
          >
            {dryRunning ? <Loader2 className="h-3.5 w-3.5 animate-spin" /> : <FlaskConical className="h-3.5 w-3.5" />}
            {t('settings.dryRunBtn')}
          </button>
        </div>

        {dryRunResult && (
          <div className="rounded-md border border-border-subtle bg-app p-3.5 space-y-2.5 text-xs">
            <div className="flex flex-wrap items-center gap-2">
              <span className="font-semibold text-text-primary">{t('settings.dryRunDecision')}</span>
              <span
                className={`rounded border px-2 py-0.5 text-[10px] font-semibold ${
                  dryRunResult.decision === 'LINKED'
                    ? 'ao-badge-success'
                    : dryRunResult.decision === 'SUGGESTED'
                      ? 'ao-badge-warn'
                      : 'border-border-subtle bg-surface text-text-secondary'
                }`}
              >
                {dryRunResult.decision}
              </span>
              {dryRunResult.explicitKeyMatch && (
                <span className="ao-badge-info rounded border px-1.5 py-0.5 text-[10px] font-medium">
                  {t('settings.dryRunExplicitKey')}
                </span>
              )}
              {dryRunResult.bestMatch && (
                <span className="text-text-secondary tabular-nums">
                  → <strong className="text-text-primary">{dryRunResult.bestMatch.itemKey}</strong>{' '}
                  ({dryRunResult.bestMatch.title}) · score{' '}
                  <strong className="text-text-primary">{Number(dryRunResult.bestMatch.score).toFixed(3)}</strong>
                </span>
              )}
            </div>

            {dryRunResult.candidates.length > 0 && (
              <div className="space-y-1 pt-1 border-t border-border-subtle">
                <p className="text-[11px] font-medium text-text-secondary">{t('settings.dryRunTopCandidates')}</p>
                {dryRunResult.candidates.map((c) => (
                  <div key={c.itemId} className="flex items-center justify-between gap-2 text-[11px] tabular-nums">
                    <span className="truncate">
                      <span className="font-mono text-text-secondary mr-1.5">{c.itemKey}</span>
                      {c.title}
                    </span>
                    <span className="shrink-0 font-mono text-text-secondary">
                      score {Number(c.score).toFixed(3)} · {c.keywordMatches} kw
                    </span>
                  </div>
                ))}
              </div>
            )}
          </div>
        )}

        <div className="pt-2 border-t border-border-subtle space-y-2">
          <div className="flex items-center justify-between">
            <h3 className="flex items-center gap-1.5 text-xs font-semibold text-text-primary">
              <GitCommitHorizontal className="h-3.5 w-3.5 text-text-secondary" />
              {t('settings.deliveriesTitle', { count: deliveries.length })}
            </h3>
            {loadingDeliveries && <Loader2 className="h-3 w-3 animate-spin text-text-secondary" />}
          </div>
          {deliveries.length === 0 ? (
            <p className="text-xs text-text-secondary">{t('settings.deliveriesEmpty')}</p>
          ) : (
            <div className="max-h-60 overflow-y-auto divide-y divide-border-subtle rounded-md border border-border-subtle bg-app">
              {deliveries.map((row) => (
                <div key={row.link.id} className="flex items-start justify-between gap-3 px-3 py-2 text-xs">
                  <div className="min-w-0">
                    <div className="flex flex-wrap items-center gap-1.5">
                      <span
                        className={`rounded border px-1.5 py-0.5 text-[10px] font-medium ${
                          row.link.status === 'LINKED'
                            ? 'ao-badge-success'
                            : row.link.status === 'SUGGESTED'
                              ? 'ao-badge-warn'
                              : 'border-border-subtle bg-surface text-text-secondary'
                        }`}
                      >
                        {row.link.status}
                      </span>
                      <span className="font-mono text-[10px] text-text-secondary">{row.itemKey}</span>
                      <span className="text-[10px] text-text-secondary tabular-nums">
                        score {Number(row.link.matchScore).toFixed(3)}
                      </span>
                    </div>
                    <p className="mt-0.5 truncate text-text-primary">{row.link.commitMessage}</p>
                    <p className="text-[10px] text-text-secondary">
                      {row.link.commitSha.slice(0, 7)} · {formatLocalDateTime(row.link.createdAt)}
                    </p>
                  </div>
                  <a
                    href={row.link.effectiveUrl}
                    target="_blank"
                    rel="noopener noreferrer"
                    className="shrink-0 text-text-secondary hover:text-accent"
                    title={t('settings.viewCommitTooltip')}
                  >
                    <ExternalLink className="h-3.5 w-3.5" />
                  </a>
                </div>
              ))}
            </div>
          )}
        </div>
      </section>

      {/* Exportar / Importar */}
      <section className="rounded-lg border border-border-subtle bg-surface p-5 space-y-4">
        <div>
          <h2 className="text-sm font-semibold text-text-primary">{t('settings.exportImportTitle')}</h2>
          <p className="mt-0.5 text-xs text-text-secondary">
            {t('settings.exportImportDesc')}
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2.5">
          <button
            type="button"
            disabled={exporting !== null}
            onClick={() => void handleExport('json')}
            className="inline-flex items-center gap-1.5 rounded-md border border-border-subtle bg-app px-3.5 py-2 text-xs font-medium text-text-primary hover:border-accent disabled:opacity-60 cursor-pointer"
          >
            {exporting === 'json' ? (
              <Loader2 className="h-3.5 w-3.5 animate-spin" />
            ) : (
              <Download className="h-3.5 w-3.5" />
            )}
            {t('settings.exportJson')}
          </button>

          <button
            type="button"
            disabled={exporting !== null}
            onClick={() => void handleExport('csv')}
            className="inline-flex items-center gap-1.5 rounded-md border border-border-subtle bg-app px-3.5 py-2 text-xs font-medium text-text-primary hover:border-accent disabled:opacity-60 cursor-pointer"
          >
            {exporting === 'csv' ? (
              <Loader2 className="h-3.5 w-3.5 animate-spin" />
            ) : (
              <Download className="h-3.5 w-3.5" />
            )}
            {t('settings.exportCsv')}
          </button>

          {canEdit && (
            <>
              <input
                ref={fileInputRef}
                type="file"
                accept=".json,.csv,application/json,text/csv"
                onChange={(e) => void handleImportFile(e)}
                className="hidden"
              />
              <button
                type="button"
                disabled={importing}
                onClick={() => fileInputRef.current?.click()}
                className="inline-flex items-center gap-1.5 rounded-md bg-accent px-3.5 py-2 text-xs font-medium text-white hover:bg-accent-hover disabled:opacity-60 cursor-pointer"
              >
                {importing ? (
                  <Loader2 className="h-3.5 w-3.5 animate-spin" />
                ) : (
                  <Upload className="h-3.5 w-3.5" />
                )}
                {t('settings.importBtn')}
              </button>
            </>
          )}
        </div>

        {importSummary && (
          <p className="rounded-md border border-emerald-200 bg-emerald-50/70 px-3 py-2 text-xs text-emerald-800 dark:border-emerald-900/70 dark:bg-emerald-950/30 dark:text-emerald-200">
            {importSummary}
          </p>
        )}
      </section>
    </div>
  );
}
