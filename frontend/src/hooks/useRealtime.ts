import { useEffect, useRef, useState } from 'react';

export interface RealtimeHandlers {
  onBoardChanged?: (payload: { itemId?: string; action?: string; status?: string }) => void;
  onChatMessage?: (payload: unknown) => void;
  onChatDeleted?: (payload: { messageId?: string }) => void;
  onChatChannelsChanged?: (payload: { channelId?: string; deleted?: boolean }) => void;
  onChatTyping?: (payload: {
    userId?: string;
    userName?: string;
    channelType?: string;
    projectId?: string;
    channelId?: string;
    recipientId?: string;
  }) => void;
  onChatRead?: (payload: { teamId?: string; scopeKey?: string }) => void;
  onNotification?: (payload: unknown) => void;
}

interface UseRealtimeOptions {
  enabled: boolean;
  teamId?: string | null;
  projectId?: string | null;
  handlers: RealtimeHandlers;
}

export function useRealtime({ enabled, teamId, projectId, handlers }: UseRealtimeOptions) {
  const [connected, setConnected] = useState(false);
  const handlersRef = useRef(handlers);
  handlersRef.current = handlers;

  useEffect(() => {
    if (!enabled) {
      setConnected(false);
      return;
    }

    const params = new URLSearchParams();
    if (teamId) params.set('teamId', teamId);
    if (projectId) params.set('projectId', projectId);
    const qs = params.toString();
    const url = `/api/realtime/stream${qs ? `?${qs}` : ''}`;

    const es = new EventSource(url, { withCredentials: true });

    const safeParse = (raw: string) => {
      try {
        return JSON.parse(raw);
      } catch {
        return null;
      }
    };

    es.addEventListener('connected', () => setConnected(true));
    es.onopen = () => setConnected(true);
    es.onerror = () => setConnected(false);

    es.addEventListener('board:changed', (ev) => {
      const data = safeParse((ev as MessageEvent).data);
      handlersRef.current.onBoardChanged?.(data ?? {});
    });
    es.addEventListener('chat:message', (ev) => {
      const data = safeParse((ev as MessageEvent).data);
      if (data) handlersRef.current.onChatMessage?.(data);
    });
    es.addEventListener('chat:deleted', (ev) => {
      const data = safeParse((ev as MessageEvent).data);
      if (data) handlersRef.current.onChatDeleted?.(data);
    });
    es.addEventListener('chat:channels_changed', (ev) => {
      const data = safeParse((ev as MessageEvent).data);
      if (data) handlersRef.current.onChatChannelsChanged?.(data);
    });
    es.addEventListener('chat:typing', (ev) => {
      const data = safeParse((ev as MessageEvent).data);
      if (data) handlersRef.current.onChatTyping?.(data);
    });
    es.addEventListener('chat:read', (ev) => {
      const data = safeParse((ev as MessageEvent).data);
      if (data) handlersRef.current.onChatRead?.(data);
    });
    es.addEventListener('notification:new', (ev) => {
      const data = safeParse((ev as MessageEvent).data);
      if (data) handlersRef.current.onNotification?.(data);
    });

    return () => {
      setConnected(false);
      es.close();
    };
  }, [enabled, teamId, projectId]);

  return { connected };
}
