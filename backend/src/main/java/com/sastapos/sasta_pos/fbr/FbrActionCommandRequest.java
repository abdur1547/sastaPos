package com.sastapos.sasta_pos.fbr;

import jakarta.validation.constraints.NotNull;
import java.util.Map;
import java.util.UUID;

public record FbrActionCommandRequest(
        @NotNull(message = "commandId is required")
        UUID commandId,

        @NotNull(message = "action is required")
        FbrAction action,

        Integer expectedStateVersion,
        UUID targetAttemptId,
        String reason,
        UUID businessOperationId,
        Map<String, Object> payload
) {
}

