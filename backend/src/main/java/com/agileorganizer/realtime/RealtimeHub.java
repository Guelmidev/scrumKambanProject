package com.agileorganizer.realtime;

import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

@Service
public class RealtimeHub {

    private static final long SSE_TIMEOUT_MS = 30L * 60 * 1000; // 30 minutes

    private final List<ClientSubscription> subscriptions = new CopyOnWriteArrayList<>();

    public SseEmitter subscribe(UUID userId, UUID teamId, UUID projectId) {
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        ClientSubscription sub = new ClientSubscription(emitter, userId, teamId, projectId);
        subscriptions.add(sub);

        Runnable cleanup = () -> subscriptions.remove(sub);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(ex -> cleanup.run());

        try {
            synchronized (sub) {
                emitter.send(SseEmitter.event()
                        .name("connected")
                        .data(Map.of("ts", Instant.now().toString())));
            }
        } catch (IOException ex) {
            cleanup.run();
            try {
                emitter.completeWithError(ex);
            } catch (Exception ignored) {
                // ignore secondary completion error
            }
        }
        return emitter;
    }

    public void publishToProject(UUID projectId, String eventName, Object payload) {
        if (projectId == null) return;
        sendMatching(sub -> projectId.equals(sub.projectId()), eventName, payload);
    }

    public void publishToTeam(UUID teamId, String eventName, Object payload) {
        if (teamId == null) return;
        sendMatching(sub -> teamId.equals(sub.teamId()), eventName, payload);
    }

    public void publishToUser(UUID userId, String eventName, Object payload) {
        if (userId == null) return;
        sendMatching(sub -> userId.equals(sub.userId()), eventName, payload);
    }

    public void publishToUsers(Collection<UUID> userIds, String eventName, Object payload) {
        if (userIds == null || userIds.isEmpty()) return;
        Set<UUID> targetSet = new HashSet<>(userIds);
        sendMatching(sub -> targetSet.contains(sub.userId()), eventName, payload);
    }

    public void disconnectUserFromTeam(UUID userId, UUID teamId, Collection<UUID> projectIds) {
        if (userId == null) return;
        Set<UUID> projectSet = projectIds != null ? new HashSet<>(projectIds) : Set.of();
        disconnectMatching(sub -> userId.equals(sub.userId())
                && ((teamId != null && teamId.equals(sub.teamId()))
                || (sub.projectId() != null && projectSet.contains(sub.projectId()))));
    }

    public void disconnectTeam(UUID teamId, Collection<UUID> projectIds) {
        Set<UUID> projectSet = projectIds != null ? new HashSet<>(projectIds) : Set.of();
        disconnectMatching(sub -> (teamId != null && teamId.equals(sub.teamId()))
                || (sub.projectId() != null && projectSet.contains(sub.projectId())));
    }

    public void disconnectProject(UUID projectId) {
        if (projectId == null) return;
        disconnectMatching(sub -> projectId.equals(sub.projectId()));
    }

    private void disconnectMatching(java.util.function.Predicate<ClientSubscription> matcher) {
        for (ClientSubscription sub : subscriptions) {
            if (!matcher.test(sub)) continue;
            subscriptions.remove(sub);
            try {
                synchronized (sub) {
                    sub.emitter().complete();
                }
            } catch (Exception ignored) {
                // ignore completion error
            }
        }
    }

    private void sendMatching(java.util.function.Predicate<ClientSubscription> matcher,
                              String eventName,
                              Object payload) {
        for (ClientSubscription sub : subscriptions) {
            if (!matcher.test(sub)) continue;
            try {
                synchronized (sub) {
                    sub.emitter().send(SseEmitter.event().name(eventName).data(payload));
                }
            } catch (Exception ex) {
                subscriptions.remove(sub);
                try {
                    sub.emitter().completeWithError(ex);
                } catch (Exception ignored) {
                    // ignore secondary completion error
                }
            }
        }
    }

    private record ClientSubscription(SseEmitter emitter, UUID userId, UUID teamId, UUID projectId) {
    }
}
