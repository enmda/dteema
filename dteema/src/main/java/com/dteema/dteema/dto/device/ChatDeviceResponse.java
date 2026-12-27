package com.dteema.dteema.dto.device;

import lombok.Builder;

import java.util.UUID;

@Builder
public record ChatDeviceResponse(
        UUID deviceId,
        UUID userId,
        String username,
        String identityKey,
        String signingKey
) {
}
