package com.dteema.dteema.dto.chat;

import java.time.Instant;
import java.util.UUID;

public record WebSocketSentResponse(String type, UUID messageId, Instant createdAt) {
}
