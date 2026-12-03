package com.autodev.backend.exception;

import java.util.List;

public final class AutoDevExceptions {

    private AutoDevExceptions() {
    }

    public static class ResourceNotFoundException extends RuntimeException {
        public ResourceNotFoundException(String message) {
            super(message);
        }
    }

    public static class BadRequestException extends RuntimeException {
        private final List<String> details;

        public BadRequestException(String message) {
            super(message);
            this.details = List.of();
        }

        public BadRequestException(String message, List<String> details) {
            super(message);
            this.details = details == null ? List.of() : List.copyOf(details);
        }

        public List<String> getDetails() {
            return details;
        }
    }

    public static class DuplicateRunException extends RuntimeException {
        private final Long existingRunId;

        public DuplicateRunException(String message, Long existingRunId) {
            super(message);
            this.existingRunId = existingRunId;
        }

        public Long getExistingRunId() {
            return existingRunId;
        }
    }

    public static class KillSwitchActiveException extends RuntimeException {
        public KillSwitchActiveException(String message) {
            super(message);
        }
    }
}
