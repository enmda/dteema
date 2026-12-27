package com.dteema.dteema.dto.chat;

import lombok.Builder;

import java.util.Set;
import java.util.UUID;

/** The device sets are only filled in when a message was not encrypted for the right devices. */
@Builder
public record WebSocketErrorResponse(
        String type,
        String message,
        UUID messageId,
        Set<UUID> missingDevices,
        Set<UUID> unknownDevices
) {
}
