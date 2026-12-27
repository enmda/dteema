package com.dteema.dteema.dto.device;

import lombok.Builder;

import java.time.Instant;
import java.util.UUID;

@Builder
public record DeviceResponse(
        UUID id,
        String name,
        String identityKey,
        String signingKey,
        long oneTimeKeyCount,
        Instant createdAt
) {
}
