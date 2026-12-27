package com.dteema.dteema.dto.device;

import lombok.Builder;

import java.util.UUID;

/** fallback is true when the device had no one-time keys left. */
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
