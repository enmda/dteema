package com.dteema.dteema.dto.device;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record RegisterDeviceRequest(
        @NotBlank(message = "Refresh token is required")
        String refreshToken,

        @Size(max = 100, message = "Device name must not exceed 100 characters")
        String name,

        @NotBlank(message = "Identity key is required")
        @Size(max = 64, message = "Identity key must not exceed 64 characters")
        String identityKey,

        @NotBlank(message = "Signing key is required")
        @Size(max = 64, message = "Signing key must not exceed 64 characters")
        String signingKey,

        @NotNull(message = "Fallback key is required")
        @Valid
        SignedKeyRequest fallbackKey,

        @NotNull(message = "One-time keys are required")
        @Size(max = 100, message = "At most 100 one-time keys can be uploaded at once")
        List<@NotNull(message = "One-time key must not be null") @Valid SignedKeyRequest> oneTimeKeys
) {
}
