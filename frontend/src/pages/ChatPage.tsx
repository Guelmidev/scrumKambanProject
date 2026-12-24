import { useCallback, useEffect, useMemo, useRef, useState, type FormEvent } from 'react';
import { useSearchParams } from 'react-router-dom';
import {
  AtSign,
  FolderKanban,
  Hash,
  Loader2,
  Lock,
  MessageCircle,
  Plus,
  Send,
  Trash2,
  X,
} from 'lucide-react';
import { chatApi } from '../api/endpoints';
import { useAuth } from '../context/AuthContext';
import { useWorkspace } from '../context/WorkspaceContext';
import { useRealtime } from '../hooks/useRealtime';
import { useToast } from '../components/ToastProvider';
import { useI18n } from '../i18n/I18nContext';
import { Avatar } from '../components/Avatar';
import { RichMarkdown } from '../components/RichMarkdown';
import { canManageItems, formatLocalDateTime, getRoleLabel } from '../utils/methodology';
import type { ChatChannel, ChatChannelType, ChatMessage } from '../types/api';

export function ChatPage() {
  const { user } = useAuth();
  const { selectedTeam, openModal } = useWorkspace();
  const { showError, showSuccess } = useToast();
  const { t } = useI18n();
  const [searchParams, setSearchParams] = useSearchParams();

  const [channelType, setChannelType] = useState<ChatChannelType>('TEAM');
  const [peerId, setPeerId] = useState<string | null>(null);
  const [projectId, setProjectId] = useState<string | null>(null);
  const [customChannelId, setCustomChannelId] = useState<string | null>(null);

  const [customChannels, setCustomChannels] = useState<ChatChannel[]>([]);
  const [messages, setMessages] = useState<ChatMessage[]>([]);
  const [loading, setLoading] = useState(false);
  const [draft, setDraft] = useState('');
  const [sending, setSending] = useState(false);
  const [mentionOpen, setMentionOpen] = useState(false);

  // Create channel modal
  const [createOpen, setCreateOpen] = useState(false);
  const [newChName, setNewChName] = useState('');
  const [newChDesc, setNewChDesc] = useState('');
  const [newChPrivate, setNewChPrivate] = useState(false);
  const [newChMembers, setNewChMembers] = useState<string[]>([]);
  const [creatingCh, setCreatingCh] = useState(false);

  const [unreadByScope, setUnreadByScope] = useState<Record<string, number>>({});
  const [typingUsers, setTypingUsers] = useState<Record<string, { name: string; timer: number }>>({});
  const typingTimersRef = useRef<Record<string, number>>({});
  const lastTypingSentRef = useRef(0);

  const clearTypingUsers = useCallback(() => {
    for (const timer of Object.values(typingTimersRef.current)) {
      window.clearTimeout(timer);
    }
    typingTimersRef.current = {};
    setTypingUsers({});
  }, []);

  useEffect(() => {
    clearTypingUsers();
    return clearTypingUsers;
  }, [selectedTeam?.id, channelType, peerId, projectId, customChannelId, clearTypingUsers]);

  const bottomRef = useRef<HTMLDivElement>(null);
  const loadReqIdRef = useRef(0);

  // Sync active selection from URL params
  useEffect(() => {
    const qPeer = searchParams.get('peer');
    const qProject = searchParams.get('project');
    const qChannel = searchParams.get('channelId');
    if (qPeer) {
      setChannelType('DM');
      setPeerId(qPeer);
      setProjectId(null);
      setCustomChannelId(null);
    } else if (qProject) {
      setChannelType('PROJECT');
      setProjectId(qProject);
      setPeerId(null);
      setCustomChannelId(null);
    } else if (qChannel) {
      setChannelType('CHANNEL');
      setCustomChannelId(qChannel);
      setPeerId(null);
      setProjectId(null);
    } else {
      setChannelType('TEAM');
      setPeerId(null);
      setProjectId(null);
      setCustomChannelId(null);
    }
  }, [searchParams]);

  const otherMembers = useMemo(
    () => (selectedTeam?.members ?? []).filter((m) => m.userId !== user?.id),
    [selectedTeam?.members, user?.id]
  );

  const teamProjects = selectedTeam?.projects ?? [];
  const activePeer = useMemo(() => otherMembers.find((m) => m.userId === peerId) ?? null, [otherMembers, peerId]);
  const activeProject = useMemo(() => teamProjects.find((p) => p.id === projectId) ?? null, [teamProjects, projectId]);
  const activeCustomChannel = useMemo(
    () => customChannels.find((c) => c.id === customChannelId) ?? null,
    [customChannels, customChannelId]
  );

  const canManageChannels = canManageItems(selectedTeam?.myRole);
  const canModerate = selectedTeam?.myRole === 'OWNER' || selectedTeam?.myRole === 'SM';

  const scrollToBottom = () => {
    window.setTimeout(() => bottomRef.current?.scrollIntoView({ behavior: 'smooth' }), 40);
  };

  const [channelsLoadedForTeamId, setChannelsLoadedForTeamId] = useState<string | null>(null);

  const loadChannels = useCallback(async () => {
    if (!selectedTeam?.id) {
      setCustomChannels([]);
      setChannelsLoadedForTeamId(null);
      return;
    }
    try {
      const list = await chatApi.listChannels(selectedTeam.id);
      setCustomChannels(list);
      setChannelsLoadedForTeamId(selectedTeam.id);
    } catch {
      setCustomChannels([]);
      setChannelsLoadedForTeamId(selectedTeam.id);
    }
  }, [selectedTeam?.id]);

  useEffect(() => {
    if (
      channelType === 'CHANNEL' &&
      customChannelId &&
      channelsLoadedForTeamId === selectedTeam?.id &&
      !customChannels.some((c) => c.id === customChannelId)
    ) {
      setChannelType('TEAM');
      setCustomChannelId(null);
      setSearchParams({});
    }
  }, [channelType, customChannelId, channelsLoadedForTeamId, selectedTeam?.id, customChannels, setSearchParams]);

  useEffect(() => {
    if (
      channelType === 'DM' &&
      peerId &&
      selectedTeam &&
      !otherMembers.some((m) => m.userId === peerId)
    ) {
      setChannelType('TEAM');
      setPeerId(null);
      setSearchParams({});
    }
  }, [channelType, peerId, selectedTeam, otherMembers, setSearchParams]);

  const refreshUnread = useCallback(async () => {
    if (!selectedTeam?.id) {
      setUnreadByScope({});
      return;
    }
    try {
      const res = await chatApi.getUnread(selectedTeam.id);
      setUnreadByScope(res.byScope ?? {});
    } catch {
      // ignore silent refresh failure
    }
  }, [selectedTeam?.id]);

  useEffect(() => {
    void loadChannels();
    void refreshUnread();
  }, [loadChannels, refreshUnread]);

  const markActiveScopeRead = useCallback(async () => {
    if (!selectedTeam?.id) return;
    if (channelType === 'DM' && !peerId) return;
    if (channelType === 'PROJECT' && !projectId) return;
    if (channelType === 'CHANNEL' && !customChannelId) return;
    const scopeKey =
      channelType === 'TEAM'
        ? 'TEAM'
        : channelType === 'PROJECT'
          ? `PROJECT:${projectId}`
          : channelType === 'CHANNEL'
            ? `CHANNEL:${customChannelId}`
            : `DM:${peerId}`;
    setUnreadByScope((prev) => {
      if (!prev[scopeKey]) return prev;
      const next = { ...prev };
      delete next[scopeKey];
      return next;
    });
    try {
      await chatApi.markRead(selectedTeam.id, {
        channelType,
        peerId: channelType === 'DM' ? peerId ?? undefined : undefined,
        projectId: channelType === 'PROJECT' ? projectId ?? undefined : undefined,
        channelId: channelType === 'CHANNEL' ? customChannelId ?? undefined : undefined,
      });
      window.dispatchEvent(new CustomEvent('ao:chat-unread-changed'));
    } catch {
      // silent
    }
  }, [selectedTeam?.id, channelType, peerId, projectId, customChannelId]);

  const loadMessages = useCallback(async () => {
    const reqId = ++loadReqIdRef.current;
    if (!selectedTeam?.id) {
      setMessages([]);
      setLoading(false);
      return;
    }
    if (channelType === 'DM' && !peerId) {
      setMessages([]);
      setLoading(false);
      return;
    }
    if (channelType === 'PROJECT' && !projectId) {
      setMessages([]);
      setLoading(false);
      return;
    }
    if (channelType === 'CHANNEL' && !customChannelId) {
      setMessages([]);
      setLoading(false);
      return;
    }

    setLoading(true);
    try {
      const data = await chatApi.listMessages(selectedTeam.id, channelType, {
        peerId: peerId ?? undefined,
        projectId: projectId ?? undefined,
        channelId: customChannelId ?? undefined,
        limit: 80,
      });
      if (reqId !== loadReqIdRef.current) return;
      setMessages(data);
      scrollToBottom();
      void markActiveScopeRead();
    } catch (err) {
      if (reqId !== loadReqIdRef.current) return;
      setMessages([]);
      showError(err, t('chat.loadError'));
    } finally {
      if (reqId === loadReqIdRef.current) {
        setLoading(false);
      }
    }
  }, [selectedTeam?.id, channelType, peerId, projectId, customChannelId, showError, markActiveScopeRead, t]);

  useEffect(() => {
    void loadMessages();
  }, [loadMessages]);

  const { connected } = useRealtime({
    enabled: Boolean(selectedTeam?.id),
    teamId: selectedTeam?.id ?? null,
    handlers: {
      onChatChannelsChanged: () => {
        void loadChannels();
      },
      onChatMessage: (raw) => {
        const msg = raw as ChatMessage;
        if (!msg || !msg.id) return;
        const belongsHere =
          (channelType === 'TEAM' && msg.channelType === 'TEAM') ||
          (channelType === 'PROJECT' && msg.channelType === 'PROJECT' && msg.projectId === projectId) ||
          (channelType === 'CHANNEL' && msg.channelType === 'CHANNEL' && msg.channelId === customChannelId) ||
          (channelType === 'DM' &&
            msg.channelType === 'DM' &&
            ((msg.senderId === user?.id && msg.recipientId === peerId) ||
              (msg.senderId === peerId && msg.recipientId === user?.id)));
        if (!belongsHere) {
          if (msg.senderId !== user?.id) {
            void refreshUnread();
          }
          return;
        }
        setMessages((prev) => (prev.some((m) => m.id === msg.id) ? prev : [...prev, msg]));
        scrollToBottom();
        if (msg.senderId !== user?.id) {
          void markActiveScopeRead();
        }
      },
      onChatTyping: (evt) => {
        if (!evt.userId || evt.userId === user?.id || !evt.userName) return;
        const matches =
          (channelType === 'TEAM' && evt.channelType === 'TEAM') ||
          (channelType === 'PROJECT' && evt.channelType === 'PROJECT' && evt.projectId === projectId) ||
          (channelType === 'CHANNEL' && evt.channelType === 'CHANNEL' && evt.channelId === customChannelId) ||
          (channelType === 'DM' &&
            evt.channelType === 'DM' &&
            evt.userId === peerId &&
            evt.recipientId === user?.id);
        if (!matches) return;
        const uid = evt.userId;
        const uname = evt.userName;
        if (typingTimersRef.current[uid]) {
          window.clearTimeout(typingTimersRef.current[uid]);
        }
        const timer = window.setTimeout(() => {
          delete typingTimersRef.current[uid];
          setTypingUsers((cur) => {
            const next = { ...cur };
            delete next[uid];
            return next;
          });
        }, 3500);
        typingTimersRef.current[uid] = timer;
        setTypingUsers((prev) => ({ ...prev, [uid]: { name: uname, timer } }));
      },
      onChatDeleted: (evt) => {
        if (!evt.messageId) return;
        setMessages((prev) => prev.filter((m) => m.id !== evt.messageId));
      },
    },
  });

  const handleSend = async (e: FormEvent) => {
    e.preventDefault();
    const content = draft.trim();
    if (!selectedTeam?.id || !content) return;
    if (channelType === 'DM' && !peerId) return;
    if (channelType === 'PROJECT' && !projectId) return;
    if (channelType === 'CHANNEL' && !customChannelId) return;
    setSending(true);
    try {
      const sent = await chatApi.sendMessage(selectedTeam.id, {
        channelType,
        recipientId: channelType === 'DM' ? peerId ?? undefined : undefined,
        projectId: channelType === 'PROJECT' ? projectId ?? undefined : undefined,
        channelId: channelType === 'CHANNEL' ? customChannelId ?? undefined : undefined,
        content,
      });
      setMessages((prev) => (prev.some((m) => m.id === sent.id) ? prev : [...prev, sent]));
      setDraft('');
      setMentionOpen(false);
      scrollToBottom();
      window.dispatchEvent(new CustomEvent('ao:chat-unread-changed'));
    } catch (err) {
      showError(err, t('chat.sendError'));
    } finally {
      setSending(false);
    }
  };

  const handleDeleteMessage = async (messageId: string) => {
    try {
      await chatApi.deleteMessage(messageId);
      setMessages((prev) => prev.filter((m) => m.id !== messageId));
    } catch (err) {
      showError(err, t('chat.deleteMsgError'));
    }
  };

  const handleCreateChannel = async (e: FormEvent) => {
    e.preventDefault();
    if (!selectedTeam?.id || !newChName.trim()) return;
    setCreatingCh(true);
    try {
      const created = await chatApi.createChannel(selectedTeam.id, {
        name: newChName.trim(),
        description: newChDesc.trim() || undefined,
        isPrivate: newChPrivate,
        memberIds: newChPrivate ? newChMembers : undefined,
      });
      setCustomChannels((prev) => [...prev, created].sort((a, b) => a.name.localeCompare(b.name)));
      setCreateOpen(false);
      setNewChName('');
      setNewChDesc('');
      setNewChPrivate(false);
      setNewChMembers([]);
      setSearchParams({ channelId: created.id });
      showSuccess(t('chat.channelCreated', { name: created.name }));
    } catch (err) {
      showError(err, t('chat.createChannelError'));
    } finally {
      setCreatingCh(false);
    }
  };

  const handleDeleteChannel = async (ch: ChatChannel) => {
    if (!window.confirm(t('chat.deleteChannelConfirm', { name: ch.name }))) return;
    try {
      await chatApi.deleteChannel(ch.id);
      setCustomChannels((prev) => prev.filter((c) => c.id !== ch.id));
      if (customChannelId === ch.id) {
        setSearchParams({});
      }
      showSuccess(t('chat.channelDeleted', { name: ch.name }));
    } catch (err) {
      showError(err, t('chat.deleteChannelError'));
    }
  };

  const insertMention = (handle: string) => {
    setDraft((prev) => `${prev}${prev && !prev.endsWith(' ') ? ' ' : ''}@${handle} `);
    setMentionOpen(false);
  };

  if (!selectedTeam) {
    return (
      <div className="flex flex-1 items-center justify-center p-6">
        <div className="w-full max-w-md rounded-lg border border-border-subtle bg-surface p-6 text-center">
          <h1 className="text-base font-semibold">{t('chat.noTeamTitle')}</h1>
          <p className="mt-2 text-sm text-text-secondary">
            {t('chat.noTeamSubtitle')}
          </p>
          <button
            type="button"
            onClick={() => openModal('team')}
            className="mt-4 rounded-md bg-accent px-4 py-2 text-xs font-medium text-white hover:bg-accent-hover cursor-pointer"
          >
            {t('chat.createTeam')}
          </button>
        </div>
      </div>
    );
  }

  return (
    <div className="mx-auto flex w-full max-w-6xl flex-1 overflow-hidden px-4 py-4">
      <div className="flex flex-1 overflow-hidden rounded-xl border border-border-subtle bg-surface min-h-[560px]">
        {/* Sidebar en 3 bloques: Equipo, Proyectos, Mensajes privados */}
        <aside className="flex w-64 shrink-0 flex-col border-r border-border-subtle bg-app/50">
          <div className="flex items-center justify-between border-b border-border-subtle px-4 py-3">
            <div className="min-w-0">
              <p className="truncate text-sm font-semibold text-text-primary">{selectedTeam.name}</p>
              <p className="flex items-center gap-1.5 text-[11px] text-text-secondary">
                <span className={`h-2 w-2 rounded-full ${connected ? 'bg-emerald-500' : 'bg-amber-400'}`} />
                {connected ? t('chat.live') : t('chat.connecting')}
              </p>
            </div>
          </div>

          <div className="flex-1 overflow-y-auto p-2.5 space-y-5">
            {/* Bloque 1: Equipo */}
            <div>
              <div className="flex items-center justify-between px-2 pb-1">
                <p className="text-[10px] font-semibold uppercase tracking-wider text-text-secondary">
                  {t('chat.sectionTeam')}
                </p>
                {canManageChannels && (
                  <button
                    type="button"
                    onClick={() => setCreateOpen(true)}
                    title={t('chat.createChannelTooltip')}
                    className="rounded p-0.5 text-text-secondary hover:bg-surface hover:text-accent cursor-pointer"
                  >
                    <Plus className="h-3.5 w-3.5" />
                  </button>
                )}
              </div>
              <div className="space-y-0.5">
                <button
                  type="button"
                  onClick={() => setSearchParams({})}
                  className={`flex w-full items-center gap-2 rounded-md px-2.5 py-1.5 text-left text-xs font-medium cursor-pointer ${
                    channelType === 'TEAM' ? 'bg-accent/10 text-accent' : 'text-text-primary hover:bg-surface'
                  }`}
                >
                  <Hash className="h-3.5 w-3.5 shrink-0" />
                  <span className="truncate">general</span>
                  {(unreadByScope.TEAM ?? 0) > 0 && (
                    <span className="ml-auto inline-flex h-4 min-w-[16px] items-center justify-center rounded-full bg-red-600 px-1 text-[10px] font-semibold text-white tabular-nums">
                      {unreadByScope.TEAM}
                    </span>
                  )}
                </button>

                {customChannels.map((ch) => (
                  <div
                    key={ch.id}
                    className={`group flex items-center justify-between rounded-md pr-1 ${
                      channelType === 'CHANNEL' && customChannelId === ch.id
                        ? 'bg-accent/10 text-accent'
                        : 'text-text-primary hover:bg-surface'
                    }`}
                  >
                    <button
                      type="button"
                      onClick={() => setSearchParams({ channelId: ch.id })}
                      className="flex min-w-0 flex-1 items-center gap-2 px-2.5 py-1.5 text-left text-xs font-medium cursor-pointer"
                    >
                      {ch.isPrivate ? (
                        <Lock className="h-3.5 w-3.5 shrink-0 opacity-80" />
                      ) : (
                        <Hash className="h-3.5 w-3.5 shrink-0" />
                      )}
                      <span className="truncate">{ch.name}</span>
                      {(unreadByScope[`CHANNEL:${ch.id}`] ?? 0) > 0 && (
                        <span className="ml-auto inline-flex h-4 min-w-[16px] items-center justify-center rounded-full bg-red-600 px-1 text-[10px] font-semibold text-white tabular-nums">
                          {unreadByScope[`CHANNEL:${ch.id}`]}
                        </span>
                      )}
                    </button>
                    {canManageChannels && (
                      <button
                        type="button"
                        onClick={() => void handleDeleteChannel(ch)}
                        title={t('chat.deleteChannelTooltip')}
                        className="opacity-100 sm:opacity-0 sm:group-hover:opacity-100 focus:opacity-100 rounded p-1 text-text-secondary hover:text-red-500 cursor-pointer"
                      >
                        <Trash2 className="h-3 w-3" />
                      </button>
                    )}
                  </div>
                ))}
              </div>
            </div>

            {/* Bloque 2: Proyectos */}
            <div>
              <p className="px-2 pb-1 text-[10px] font-semibold uppercase tracking-wider text-text-secondary">
                {t('chat.sectionProjects')}
              </p>
              {teamProjects.length === 0 ? (
                <p className="px-2 py-1 text-[11px] text-text-secondary">{t('chat.noProjects')}</p>
              ) : (
                <div className="space-y-0.5">
                  {teamProjects.map((proj) => (
                    <button
                      key={proj.id}
                      type="button"
                      onClick={() => setSearchParams({ project: proj.id })}
                      className={`flex w-full items-center gap-2 rounded-md px-2.5 py-1.5 text-left text-xs font-medium cursor-pointer ${
                        channelType === 'PROJECT' && projectId === proj.id
                          ? 'bg-accent/10 text-accent'
                          : 'text-text-primary hover:bg-surface'
                      }`}
                    >
                      <FolderKanban className="h-3.5 w-3.5 shrink-0 opacity-80" />
                      <span className="truncate">{proj.name}</span>
                      {(unreadByScope[`PROJECT:${proj.id}`] ?? 0) > 0 ? (
                        <span className="ml-auto inline-flex h-4 min-w-[16px] items-center justify-center rounded-full bg-red-600 px-1 text-[10px] font-semibold text-white tabular-nums">
                          {unreadByScope[`PROJECT:${proj.id}`]}
                        </span>
                      ) : (
                        <span className="ml-auto font-mono text-[9px] opacity-60">{proj.projectKey}</span>
                      )}
                    </button>
                  ))}
                </div>
              )}
            </div>

            {/* Bloque 3: Mensajes privados */}
            <div>
              <p className="px-2 pb-1 text-[10px] font-semibold uppercase tracking-wider text-text-secondary">
                {t('chat.sectionDms')}
              </p>
              {otherMembers.length === 0 ? (
                <p className="px-2 py-1 text-[11px] text-text-secondary">
                  {t('chat.noPeers')}
                </p>
              ) : (
                <div className="space-y-0.5">
                  {otherMembers.map((m) => (
                    <button
                      key={m.userId}
                      type="button"
                      onClick={() => setSearchParams({ peer: m.userId })}
                      className={`flex w-full items-center gap-2 rounded-md px-2 py-1.5 text-left cursor-pointer ${
                        channelType === 'DM' && peerId === m.userId
                          ? 'bg-accent/10 text-accent'
                          : 'text-text-primary hover:bg-surface'
                      }`}
                    >
                      <Avatar name={m.name} src={m.avatarUrl} size="xs" />
                      <div className="min-w-0 flex-1">
                        <p className="truncate text-xs font-medium">{m.name}</p>
                        <p className="text-[10px] text-text-secondary">{getRoleLabel(m.role)}</p>
                      </div>
                      {(unreadByScope[`DM:${m.userId}`] ?? 0) > 0 && (
                        <span className="ml-auto inline-flex h-4 min-w-[16px] items-center justify-center rounded-full bg-red-600 px-1 text-[10px] font-semibold text-white tabular-nums">
                          {unreadByScope[`DM:${m.userId}`]}
                        </span>
                      )}
                    </button>
                  ))}
                </div>
              )}
            </div>
          </div>
        </aside>

        {/* Área de mensajes */}
        <section className="flex min-w-0 flex-1 flex-col">
          <div className="flex items-center gap-2.5 border-b border-border-subtle px-5 py-3">
            {channelType === 'TEAM' && (
              <>
                <Hash className="h-4 w-4 text-accent" />
                <div>
                  <h1 className="text-sm font-semibold text-text-primary">general</h1>
                  <p className="text-[11px] text-text-secondary">{t('chat.generalSubtitle')}</p>
                </div>
              </>
            )}
            {channelType === 'PROJECT' && activeProject && (
              <>
                <FolderKanban className="h-4 w-4 text-accent" />
                <div>
                  <h1 className="text-sm font-semibold text-text-primary">{activeProject.name}</h1>
                  <p className="text-[11px] text-text-secondary">{t('chat.projectSubtitle', { key: activeProject.projectKey })}</p>
                </div>
              </>
            )}
            {channelType === 'CHANNEL' && activeCustomChannel && (
              <>
                {activeCustomChannel.isPrivate ? (
                  <Lock className="h-4 w-4 text-accent" />
                ) : (
                  <Hash className="h-4 w-4 text-accent" />
                )}
                <div>
                  <h1 className="text-sm font-semibold text-text-primary">
                    {activeCustomChannel.name}
                    {activeCustomChannel.isPrivate && (
                      <span className="ml-2 rounded border border-border-subtle bg-app px-1.5 py-0.5 text-[10px] font-medium text-text-secondary">
                        {t('chat.privateBadge', { count: activeCustomChannel.memberIds.length })}
                      </span>
                    )}
                  </h1>
                  <p className="text-[11px] text-text-secondary">
                    {activeCustomChannel.description || t('chat.teamChannelFallback')}
                  </p>
                </div>
              </>
            )}
            {channelType === 'DM' && activePeer && (
              <>
                <Avatar name={activePeer.name} src={activePeer.avatarUrl} size="md" />
                <div>
                  <h1 className="text-sm font-semibold text-text-primary">{activePeer.name}</h1>
                  <p className="text-[11px] text-text-secondary">{t('chat.dmSubtitle', { email: activePeer.email })}</p>
                </div>
              </>
            )}
          </div>

          <div className="flex-1 overflow-y-auto px-5 py-4 space-y-3">
            {loading ? (
              <div className="flex h-full items-center justify-center text-xs text-text-secondary">
                <Loader2 className="mr-2 h-4 w-4 animate-spin text-accent" />
                {t('chat.loadingMessages')}
              </div>
            ) : messages.length === 0 ? (
              <div className="flex h-full flex-col items-center justify-center gap-2 text-center text-xs text-text-secondary">
                <MessageCircle className="h-7 w-7 text-text-secondary/40" />
                <p>{t('chat.emptyMessages')}</p>
              </div>
            ) : (
              messages.map((msg) => {
                const isMine = msg.senderId === user?.id;
                const canDelete = isMine || canModerate;
                return (
                  <div
                    key={msg.id}
                    className={`group flex gap-3 rounded-lg p-2 transition-colors hover:bg-app/60 ${
                      isMine ? 'bg-accent/[0.04]' : ''
                    }`}
                  >
                    <Avatar name={msg.senderName} src={msg.senderAvatarUrl} size="md" />
                    <div className="min-w-0 flex-1">
                      <div className="flex items-center justify-between gap-2">
                        <div className="flex items-baseline gap-2">
                          <span className="text-xs font-semibold text-text-primary">{msg.senderName}</span>
                          <span className="text-[10px] text-text-secondary">{formatLocalDateTime(msg.createdAt)}</span>
                        </div>
                        {canDelete && (
                          <button
                            type="button"
                            onClick={() => void handleDeleteMessage(msg.id)}
                            title={t('chat.deleteMsgTooltip')}
                            className="opacity-100 sm:opacity-0 sm:group-hover:opacity-100 focus:opacity-100 rounded p-1 text-text-secondary hover:text-red-500 cursor-pointer"
                          >
                            <Trash2 className="h-3.5 w-3.5" />
                          </button>
                        )}
                      </div>
                      <div className="mt-1">
                        <RichMarkdown content={msg.content} className="text-xs" />
                      </div>
                    </div>
                  </div>
                );
              })
            )}
            <div ref={bottomRef} />
          </div>

          <form onSubmit={handleSend} className="relative border-t border-border-subtle p-3">
            {Object.keys(typingUsers).length > 0 && (
              <p className="mb-1.5 px-1 text-[11px] italic text-text-secondary">
                {t(Object.keys(typingUsers).length === 1 ? 'chat.typingOne' : 'chat.typingMany', {
                  names: Object.values(typingUsers).map((u) => u.name).join(', '),
                })}
              </p>
            )}
            {mentionOpen && otherMembers.length > 0 && (
              <div className="ao-popover absolute bottom-16 left-4 z-20 w-60 rounded-lg border border-border-subtle bg-surface-elevated p-1.5">
                <p className="px-2 py-1 text-[10px] font-semibold uppercase tracking-wider text-text-secondary">
                  {t('chat.mentionTitle')}
                </p>
                {otherMembers.map((m) => {
                  const handle = m.githubUsername || m.name.trim().split(/\s+/)[0];
                  return (
                    <button
                      key={m.userId}
                      type="button"
                      onClick={() => insertMention(handle)}
                      className="flex w-full items-center gap-2 rounded-md px-2 py-1.5 text-left text-xs hover:bg-app cursor-pointer"
                    >
                      <Avatar name={m.name} src={m.avatarUrl} size="xs" />
                      <span className="truncate font-medium text-text-primary">{m.name}</span>
                      <span className="ml-auto font-mono text-[10px] text-text-secondary">@{handle}</span>
                    </button>
                  );
                })}
              </div>
            )}

            <div className="flex items-end gap-2">
              {channelType !== 'DM' && otherMembers.length > 0 && (
                <button
                  type="button"
                  onClick={() => setMentionOpen((p) => !p)}
                  title={t('chat.mentionTooltip')}
                  className="inline-flex h-9 w-9 shrink-0 items-center justify-center rounded-md border border-border-subtle bg-app text-text-secondary hover:border-accent hover:text-accent cursor-pointer"
                >
                  <AtSign className="h-4 w-4" />
                </button>
              )}
              <textarea
                rows={1}
                value={draft}
                onChange={(e) => {
                  const val = e.target.value;
                  setDraft(val);
                  const now = Date.now();
                  if (val.trim() && selectedTeam?.id && now - lastTypingSentRef.current > 2500) {
                    lastTypingSentRef.current = now;
                    void chatApi
                      .sendTyping(selectedTeam.id, {
                        channelType,
                        recipientId: channelType === 'DM' ? peerId ?? undefined : undefined,
                        projectId: channelType === 'PROJECT' ? projectId ?? undefined : undefined,
                        channelId: channelType === 'CHANNEL' ? customChannelId ?? undefined : undefined,
                      })
                      .catch(() => {});
                  }
                }}
                onKeyDown={(e) => {
                  if (e.key === 'Enter' && !e.shiftKey) {
                    e.preventDefault();
                    void handleSend(e);
                  }
                }}
                placeholder={t('chat.inputPlaceholder')}
                className="min-h-[36px] max-h-28 flex-1 resize-none rounded-md border border-border-subtle bg-app px-3 py-2 text-xs text-text-primary outline-none focus:border-accent"
              />
              <button
                type="submit"
                disabled={sending || !draft.trim()}
                className="inline-flex h-9 items-center gap-1.5 rounded-md bg-accent px-3.5 text-xs font-medium text-white hover:bg-accent-hover disabled:opacity-50 cursor-pointer"
              >
                {sending ? <Loader2 className="h-3.5 w-3.5 animate-spin" /> : <Send className="h-3.5 w-3.5" />}
                {t('chat.send')}
              </button>
            </div>
          </form>
        </section>
      </div>

      {/* Modal Crear Canal (solo OWNER/PO/SM) */}
      {createOpen && (
        <div
          role="dialog"
          aria-modal="true"
          aria-label={t('chat.modalAria')}
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/45 p-4 backdrop-blur-[1px]"
          onClick={() => {
            setCreateOpen(false);
            setNewChName('');
            setNewChDesc('');
            setNewChPrivate(false);
            setNewChMembers([]);
          }}
        >
          <div
            className="ao-popover w-full max-w-md rounded-xl border border-border-subtle bg-surface-elevated p-5 space-y-4"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-center justify-between border-b border-border-subtle pb-3">
              <h2 className="text-sm font-semibold text-text-primary">{t('chat.modalTitle')}</h2>
              <button
                type="button"
                onClick={() => {
                  setCreateOpen(false);
                  setNewChName('');
                  setNewChDesc('');
                  setNewChPrivate(false);
                  setNewChMembers([]);
                }}
                className="rounded p-1 text-text-secondary hover:text-text-primary cursor-pointer"
              >
                <X className="h-4 w-4" />
              </button>
            </div>

            <form onSubmit={handleCreateChannel} className="space-y-3.5">
              <div>
                <label className="block text-xs font-medium text-text-secondary">{t('chat.channelNameLabel')}</label>
                <input
                  type="text"
                  required
                  value={newChName}
                  onChange={(e) => setNewChName(e.target.value)}
                  placeholder={t('chat.channelNamePlaceholder')}
                  className="mt-1 w-full rounded-md border border-border-subtle bg-app px-3 py-2 text-xs text-text-primary outline-none focus:border-accent"
                />
              </div>

              <div>
                <label className="block text-xs font-medium text-text-secondary">{t('chat.channelDescLabel')}</label>
                <input
                  type="text"
                  value={newChDesc}
                  onChange={(e) => setNewChDesc(e.target.value)}
                  placeholder={t('chat.channelDescPlaceholder')}
                  className="mt-1 w-full rounded-md border border-border-subtle bg-app px-3 py-2 text-xs text-text-primary outline-none focus:border-accent"
                />
              </div>

              <label className="flex cursor-pointer items-center gap-2 rounded-md border border-border-subtle bg-app p-2.5 text-xs font-medium text-text-primary">
                <input
                  type="checkbox"
                  checked={newChPrivate}
                  onChange={(e) => setNewChPrivate(e.target.checked)}
                  className="h-4 w-4 accent-accent"
                />
                <Lock className="h-3.5 w-3.5 text-text-secondary" />
                {t('chat.privateCheckbox')}
              </label>

              {newChPrivate && (
                <div className="max-h-40 overflow-y-auto rounded-md border border-border-subtle bg-app p-2 space-y-1">
                  {otherMembers.length === 0 ? (
                    <p className="text-[11px] text-text-secondary p-1">{t('chat.onlyYou')}</p>
                  ) : (
                    otherMembers.map((m) => {
                      const checked = newChMembers.includes(m.userId);
                      return (
                        <label
                          key={m.userId}
                          className="flex cursor-pointer items-center gap-2 rounded px-2 py-1 text-xs hover:bg-surface"
                        >
                          <input
                            type="checkbox"
                            checked={checked}
                            onChange={() =>
                              setNewChMembers((prev) =>
                                checked ? prev.filter((id) => id !== m.userId) : [...prev, m.userId]
                              )
                            }
                            className="h-3.5 w-3.5 accent-accent"
                          />
                          <Avatar name={m.name} src={m.avatarUrl} size="xs" />
                          <span className="truncate text-text-primary">{m.name}</span>
                        </label>
                      );
                    })
                  )}
                </div>
              )}

              <div className="flex justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={() => setCreateOpen(false)}
                  className="rounded-md border border-border-subtle px-3 py-1.5 text-xs font-medium text-text-secondary hover:text-text-primary cursor-pointer"
                >
                  {t('common.cancel')}
                </button>
                <button
                  type="submit"
                  disabled={creatingCh || !newChName.trim()}
                  className="inline-flex items-center gap-1.5 rounded-md bg-accent px-3.5 py-1.5 text-xs font-medium text-white hover:bg-accent-hover disabled:opacity-50 cursor-pointer"
                >
                  {creatingCh && <Loader2 className="h-3.5 w-3.5 animate-spin" />}
                  {t('chat.createChannelBtn')}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
}
