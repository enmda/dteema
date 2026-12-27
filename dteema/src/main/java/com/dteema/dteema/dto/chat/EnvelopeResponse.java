package com.dteema.dteema.dto.chat;

import lombok.Builder;

import java.time.Instant;
import java.util.UUID;

@Builder
public record EnvelopeResponse(
        UUID id,
        UUID messageId,
        UUID sessionId,
        UUID senderId,
        String senderUsername,
        UUID senderDeviceId,
        String senderIdentityKey,
        int type,
        String ciphertext,
        Instant createdAt
) {
}
