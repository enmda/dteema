package com.dteema.dteema.dto.device;

import lombok.Builder;

import java.util.UUID;

@Builder
public record ClaimedKeyResponse(
        UUID deviceId,
        String identityKey,
        String signingKey,
        String keyId,
        String publicKey,
        String signature,
        boolean fallback
) {
}
