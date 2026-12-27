package com.dteema.dteema.dto.chat;

import java.time.Instant;
import java.util.UUID;

/** Tells the sender that the server has stored the message for every recipient device. */
public record WebSocketSentResponse(String type, UUID messageId, Instant createdAt) {
}
