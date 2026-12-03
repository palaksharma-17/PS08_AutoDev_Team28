package com.autodev.backend.service;

import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Manages Server-Sent Event (SSE) subscriptions per run with replay support so clients
 * connecting mid-run or post-completion receive the run's full event timeline.
 */
@Service
public class SseRunStreamService {

    private static final Set<String> TERMINAL_EVENTS = Set.of(
            "PR_CREATED", "DRY_RUN_COMPLETE", "REJECTED", "FAILED", "KILLED", "COMPLETED"
    );

    private final Map<Long, CopyOnWriteArrayList<SseEmitter>> emittersByRun = new ConcurrentHashMap<>();
    private final Map<Long, List<RunSseEvent>> replayBuffer = new ConcurrentHashMap<>();

    public SseEmitter subscribe(Long runId, String fallbackStatus, String fallbackLogs) {
        SseEmitter emitter = new SseEmitter(0L);
        emittersByRun.computeIfAbsent(runId, id -> new CopyOnWriteArrayList<>()).add(emitter);

        emitter.onCompletion(() -> removeEmitter(runId, emitter));
        emitter.onTimeout(() -> removeEmitter(runId, emitter));
        emitter.onError(ex -> removeEmitter(runId, emitter));

        List<RunSseEvent> history = replayBuffer.get(runId);
        try {
            if (history != null && !history.isEmpty()) {
                for (RunSseEvent event : List.copyOf(history)) {
                    emitter.send(SseEmitter.event()
                            .name(event.type())
                            .data(Map.of(
                                    "runId", runId,
                                    "type", event.type(),
                                    "timestamp", event.timestamp().toString(),
                                    "payload", event.payload()
                            )));
                }
            } else {
                emitter.send(SseEmitter.event()
                        .name("STATUS_CHANGE")
                        .data(Map.of(
                                "runId", runId,
                                "type", "STATUS_CHANGE",
                                "timestamp", Instant.now().toString(),
                                "payload", Map.of(
                                        "status", fallbackStatus == null ? "UNKNOWN" : fallbackStatus,
                                        "message", fallbackLogs == null ? "Subscribed to run stream" : fallbackLogs
                                )
                        )));
            }
        } catch (IOException ex) {
            removeEmitter(runId, emitter);
        }

        return emitter;
    }

    public void publish(Long runId, String eventType, Map<String, Object> payload) {
        RunSseEvent event = new RunSseEvent(eventType, Instant.now(), payload);
        replayBuffer.compute(runId, (id, existing) -> {
            List<RunSseEvent> list = existing == null ? new ArrayList<>() : existing;
            if (list.size() < 400) {
                list.add(event);
            }
            return list;
        });

        CopyOnWriteArrayList<SseEmitter> emitters = emittersByRun.get(runId);
        if (emitters == null || emitters.isEmpty()) {
            return;
        }

        Map<String, Object> envelope = Map.of(
                "runId", runId,
                "type", eventType,
                "timestamp", event.timestamp().toString(),
                "payload", payload
        );

        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event().name(eventType).data(envelope));
                if (TERMINAL_EVENTS.contains(eventType)) {
                    emitter.complete();
                    removeEmitter(runId, emitter);
                }
            } catch (IOException | IllegalStateException ex) {
                removeEmitter(runId, emitter);
            }
        }
    }

    private void removeEmitter(Long runId, SseEmitter emitter) {
        CopyOnWriteArrayList<SseEmitter> list = emittersByRun.get(runId);
        if (list != null) {
            list.remove(emitter);
        }
    }

    public record RunSseEvent(String type, Instant timestamp, Map<String, Object> payload) {
    }
}
