const SseClient = (() => {
    let activeSource = null;

    function close() {
        if (activeSource) {
            activeSource.close();
            activeSource = null;
        }
    }

    function subscribeToRun(runId, handlers) {
        close();
        const token = ApiClient.getToken();
        const url = `/api/runs/${runId}/events?token=${encodeURIComponent(token || "")}`;
        const source = new EventSource(url);
        activeSource = source;

        const eventTypes = [
            "STATUS_CHANGE",
            "LOG",
            "PATCH_READY",
            "TEST_OUTPUT",
            "APPROVAL_REQUIRED",
            "PR_CREATED",
            "DRY_RUN_COMPLETE",
            "REJECTED",
            "FAILED",
            "KILLED"
        ];

        eventTypes.forEach((eventType) => {
            source.addEventListener(eventType, (evt) => {
                try {
                    const parsed = JSON.parse(evt.data);
                    handlers.onEvent?.(eventType, parsed);
                } catch (e) {
                    console.error("Failed to parse SSE event", e);
                }
            });
        });

        source.onerror = () => {
            handlers.onError?.();
        };

        return source;
    }

    return { subscribeToRun, close };
})();
