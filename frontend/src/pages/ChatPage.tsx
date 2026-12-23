import { useCallback, useEffect, useMemo, useRef, useState, type FormEvent } from 'react';
import { useSearchParams } from 'react-router-dom';
import { AtSign, Hash, Loader2, MessageCircle, Send, Trash2 } from 'lucide-react';
import { chatApi } from '../api/endpoints';
import { useAuth } from '../context/AuthContext';
import { useWorkspace } from '../context/WorkspaceContext';
import { useRealtime } from '../hooks/useRealtime';
import { useToast } from '../components/ToastProvider';
import { Avatar } from '../components/Avatar';
import { RichMarkdown } from '../components/RichMarkdown';
import { formatLocalDateTime, ROLE_LABELS } from '../utils/methodology';
import type { ChatChannelType, ChatMessage } from '../types/api';

export function ChatPage() {
  const { user } = useAuth();
  const { selectedTeam, openModal } = useWorkspace();
  const { showError } = useToast();
  const [searchParams, setSearchParams] = useSearchParams();

  const initialPeer = searchParams.get('peer');
  const [channel, setChannel] = useState<ChatChannelType>(initialPeer ? 'DM' : 'TEAM');
  const [peerId, setPeerId] = useState<string | null>(initialPeer);
  const [messages, setMessages] = useState<ChatMessage[]>([]);
  const [loading, setLoading] = useState(false);
  const [draft, setDraft] = useState('');
  const [sending, setSending] = useState(false);
  const [mentionOpen, setMentionOpen] = useState(false);

  const bottomRef = useRef<HTMLDivElement>(null);

  const teamMembers = useMemo(
    () => (selectedTeam?.members ?? []).filter((m) => m.userId !== user?.id),
    [selectedTeam?.members, user?.id]
  );

  const activePeer = useMemo(
    () => teamMembers.find((m) => m.userId === peerId) ?? null,
    [teamMembers, peerId]
  );

  const scrollToBottom = () => {
    window.setTimeout(() => bottomRef.current?.scrollIntoView({ behavior: 'smooth' }), 40);
  };

  const loadMessages = useCallback(async () => {
    if (!selectedTeam?.id) {
      setMessages([]);
      return;
    }
    if (channel === 'DM' && !peerId) {
      setMessages([]);
      return;
    }
    setLoading(true);
    try {
      const data = await chatApi.listMessages(selectedTeam.id, channel, peerId ?? undefined, 80);
      setMessages(data);
      scrollToBottom();
    } catch (err) {
      showError(err, 'No se pudieron cargar los mensajes.');
    } finally {
      setLoading(false);
    }
  }, [selectedTeam?.id, channel, peerId, showError]);

  useEffect(() => {
    void loadMessages();
  }, [loadMessages]);

  const { connected } = useRealtime({
    enabled: Boolean(selectedTeam?.id),
    teamId: selectedTeam?.id ?? null,
    handlers: {
      onChatMessage: (raw) => {
        const msg = raw as ChatMessage;
        if (!msg || !msg.id) return;
        const belongsHere =
          (channel === 'TEAM' && msg.channelType === 'TEAM') ||
          (channel === 'DM' &&
            msg.channelType === 'DM' &&
            ((msg.senderId === user?.id && msg.recipientId === peerId) ||
              (msg.senderId === peerId && msg.recipientId === user?.id)));
        if (!belongsHere) return;
        setMessages((prev) => (prev.some((m) => m.id === msg.id) ? prev : [...prev, msg]));
        scrollToBottom();
      },
      onChatDeleted: (evt) => {
        if (!evt.messageId) return;
        setMessages((prev) => prev.filter((m) => m.id !== evt.messageId));
      },
    },
  });

  const selectTeamChannel = () => {
    setChannel('TEAM');
    setPeerId(null);
    if (searchParams.has('peer')) {
      const next = new URLSearchParams(searchParams);
      next.delete('peer');
      setSearchParams(next, { replace: true });
    }
  };

  const selectDm = (targetUserId: string) => {
    setChannel('DM');
    setPeerId(targetUserId);
    setSearchParams({ peer: targetUserId }, { replace: true });
  };

  const handleSend = async (e: FormEvent) => {
    e.preventDefault();
    const content = draft.trim();
    if (!selectedTeam?.id || !content) return;
    if (channel === 'DM' && !peerId) return;

    setSending(true);
    try {
      const sent = await chatApi.sendMessage(selectedTeam.id, {
        channelType: channel,
        recipientId: channel === 'DM' ? peerId ?? undefined : undefined,
        content,
      });
      setMessages((prev) => (prev.some((m) => m.id === sent.id) ? prev : [...prev, sent]));
      setDraft('');
      setMentionOpen(false);
      scrollToBottom();
    } catch (err) {
      showError(err, 'No se pudo enviar el mensaje.');
    } finally {
      setSending(false);
    }
  };

  const handleDelete = async (messageId: string) => {
    try {
      await chatApi.deleteMessage(messageId);
      setMessages((prev) => prev.filter((m) => m.id !== messageId));
    } catch (err) {
      showError(err, 'No se pudo eliminar el mensaje.');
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
          <h1 className="text-base font-semibold">Únete o crea un equipo</h1>
          <p className="mt-2 text-sm text-text-secondary">
            Necesitas un equipo para usar el chat grupal y los mensajes privados.
          </p>
          <button
            type="button"
            onClick={() => openModal('team')}
            className="mt-4 rounded-md bg-accent px-4 py-2 text-xs font-medium text-white hover:bg-accent-hover cursor-pointer"
          >
            Crear equipo
          </button>
        </div>
      </div>
    );
  }

  const canModerate = selectedTeam.myRole === 'OWNER' || selectedTeam.myRole === 'SM';

  return (
    <div className="mx-auto flex w-full max-w-6xl flex-1 overflow-hidden px-4 py-4">
      <div className="flex flex-1 overflow-hidden rounded-xl border border-border-subtle bg-surface min-h-[540px]">
        {/* Barra lateral de canales y privados */}
        <aside className="flex w-60 shrink-0 flex-col border-r border-border-subtle bg-app/50">
          <div className="flex items-center justify-between border-b border-border-subtle px-4 py-3">
            <div className="min-w-0">
              <p className="truncate text-sm font-semibold text-text-primary">{selectedTeam.name}</p>
              <p className="flex items-center gap-1.5 text-[11px] text-text-secondary">
                <span
                  className={`h-2 w-2 rounded-full ${connected ? 'bg-emerald-500' : 'bg-amber-400'}`}
                />
                {connected ? 'En vivo' : 'Conectando…'}
              </p>
            </div>
          </div>

          <div className="flex-1 overflow-y-auto p-2.5 space-y-4">
            <div>
              <p className="px-2 pb-1 text-[10px] font-semibold uppercase tracking-wider text-text-secondary">
                Canal del equipo
              </p>
              <button
                type="button"
                onClick={selectTeamChannel}
                className={`flex w-full items-center gap-2 rounded-md px-2.5 py-2 text-left text-xs font-medium transition-colors cursor-pointer ${
                  channel === 'TEAM'
                    ? 'bg-accent/10 text-accent'
                    : 'text-text-primary hover:bg-surface'
                }`}
              >
                <Hash className="h-4 w-4 shrink-0" />
                <span className="truncate">general</span>
              </button>
            </div>

            <div>
              <p className="px-2 pb-1 text-[10px] font-semibold uppercase tracking-wider text-text-secondary">
                Mensajes privados
              </p>
              {teamMembers.length === 0 ? (
                <p className="px-2 py-1 text-[11px] text-text-secondary">
                  Invita miembros en Equipo para escribirles por privado.
                </p>
              ) : (
                <div className="space-y-0.5">
                  {teamMembers.map((m) => (
                    <button
                      key={m.userId}
                      type="button"
                      onClick={() => selectDm(m.userId)}
                      className={`flex w-full items-center gap-2 rounded-md px-2 py-1.5 text-left transition-colors cursor-pointer ${
                        channel === 'DM' && peerId === m.userId
                          ? 'bg-accent/10 text-accent'
                          : 'text-text-primary hover:bg-surface'
                      }`}
                    >
                      <Avatar name={m.name} src={m.avatarUrl} size="sm" />
                      <div className="min-w-0">
                        <p className="truncate text-xs font-medium">{m.name}</p>
                        <p className="text-[10px] text-text-secondary">{ROLE_LABELS[m.role]}</p>
                      </div>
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
            {channel === 'TEAM' ? (
              <>
                <Hash className="h-4 w-4 text-accent" />
                <div>
                  <h1 className="text-sm font-semibold text-text-primary">general</h1>
                  <p className="text-[11px] text-text-secondary">
                    Chat grupal del equipo · usa <span className="font-mono">@nombre</span> para mencionar
                  </p>
                </div>
              </>
            ) : activePeer ? (
              <>
                <Avatar name={activePeer.name} src={activePeer.avatarUrl} size="md" />
                <div>
                  <h1 className="text-sm font-semibold text-text-primary">{activePeer.name}</h1>
                  <p className="text-[11px] text-text-secondary">
                    Conversación privada · {activePeer.email}
                  </p>
                </div>
              </>
            ) : (
              <p className="text-xs text-text-secondary">Selecciona un compañero</p>
            )}
          </div>

          <div className="flex-1 overflow-y-auto px-5 py-4 space-y-3">
            {loading ? (
              <div className="flex h-full items-center justify-center text-xs text-text-secondary">
                <Loader2 className="mr-2 h-4 w-4 animate-spin text-accent" />
                Cargando mensajes…
              </div>
            ) : messages.length === 0 ? (
              <div className="flex h-full flex-col items-center justify-center gap-2 text-center text-xs text-text-secondary">
                <MessageCircle className="h-7 w-7 text-text-secondary/40" />
                <p>Todavía no hay mensajes aquí. ¡Di hola!</p>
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
                          <span className="text-xs font-semibold text-text-primary">
                            {msg.senderName}
                          </span>
                          <span className="text-[10px] text-text-secondary">
                            {formatLocalDateTime(msg.createdAt)}
                          </span>
                        </div>
                        {canDelete && (
                          <button
                            type="button"
                            onClick={() => void handleDelete(msg.id)}
                            title="Eliminar mensaje"
                            className="opacity-0 group-hover:opacity-100 rounded p-1 text-text-secondary hover:text-red-500 transition-opacity cursor-pointer"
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
            {mentionOpen && teamMembers.length > 0 && (
              <div className="ao-popover absolute bottom-16 left-4 z-20 w-60 rounded-lg border border-border-subtle bg-surface-elevated p-1.5">
                <p className="px-2 py-1 text-[10px] font-semibold uppercase tracking-wider text-text-secondary">
                  Mencionar a…
                </p>
                {teamMembers.map((m) => {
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
              {channel === 'TEAM' && teamMembers.length > 0 && (
                <button
                  type="button"
                  onClick={() => setMentionOpen((p) => !p)}
                  title="Mencionar miembro"
                  className="inline-flex h-9 w-9 shrink-0 items-center justify-center rounded-md border border-border-subtle bg-app text-text-secondary hover:border-accent hover:text-accent cursor-pointer"
                >
                  <AtSign className="h-4 w-4" />
                </button>
              )}
              <textarea
                rows={1}
                value={draft}
                onChange={(e) => setDraft(e.target.value)}
                onKeyDown={(e) => {
                  if (e.key === 'Enter' && !e.shiftKey) {
                    e.preventDefault();
                    void handleSend(e);
                  }
                }}
                placeholder={
                  channel === 'TEAM'
                    ? 'Escribe en #general… (Enter para enviar, Shift+Enter salto de línea)'
                    : `Escribe a ${activePeer?.name ?? ''}…`
                }
                className="min-h-[36px] max-h-28 flex-1 resize-none rounded-md border border-border-subtle bg-app px-3 py-2 text-xs text-text-primary outline-none focus:border-accent"
              />
              <button
                type="submit"
                disabled={sending || !draft.trim()}
                className="inline-flex h-9 items-center gap-1.5 rounded-md bg-accent px-3.5 text-xs font-medium text-white hover:bg-accent-hover disabled:opacity-50 cursor-pointer"
              >
                {sending ? <Loader2 className="h-3.5 w-3.5 animate-spin" /> : <Send className="h-3.5 w-3.5" />}
                Enviar
              </button>
            </div>
          </form>
        </section>
      </div>
    </div>
  );
}
