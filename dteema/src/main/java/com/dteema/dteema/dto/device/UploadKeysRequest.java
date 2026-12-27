package com.dteema.dteema.dto.device;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record UploadKeysRequest(
        @NotNull(message = "One-time keys are required")
        @Size(max = 100, message = "At most 100 one-time keys can be uploaded at once")
        List<@NotNull(message = "One-time key must not be null") @Valid SignedKeyRequest> oneTimeKeys,

        /** Optional: replaces the current fallback key. */
        @Valid
        SignedKeyRequest fallbackKey
) {
}
