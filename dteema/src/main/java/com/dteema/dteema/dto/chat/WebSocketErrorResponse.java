package com.dteema.dteema.dto.chat;

import lombok.Builder;

import java.util.Set;
import java.util.UUID;

@Builder
public record WebSocketErrorResponse(
        String type,
        String message,
        UUID messageId,
        Set<UUID> missingDevices,
        Set<UUID> unknownDevices
) {
}
