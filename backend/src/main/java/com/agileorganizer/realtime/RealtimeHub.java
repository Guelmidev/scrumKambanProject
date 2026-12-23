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
            emitter.send(SseEmitter.event()
                    .name("connected")
                    .data(Map.of("ts", Instant.now().toString())));
        } catch (IOException ex) {
            cleanup.run();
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

    private void sendMatching(java.util.function.Predicate<ClientSubscription> matcher,
                              String eventName,
                              Object payload) {
        for (ClientSubscription sub : subscriptions) {
            if (!matcher.test(sub)) continue;
            try {
                sub.emitter().send(SseEmitter.event().name(eventName).data(payload));
            } catch (Exception ex) {
                subscriptions.remove(sub);
            }
        }
    }

    private record ClientSubscription(SseEmitter emitter, UUID userId, UUID teamId, UUID projectId) {
    }
}
