package com.dteema.dteema.dto.device;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The signature is the device's Ed25519 signature over the publicKey text exactly as sent. */
public record SignedKeyRequest(
        @NotBlank(message = "Key ID is required")
        @Size(max = 64, message = "Key ID must not exceed 64 characters")
        String keyId,

        @NotBlank(message = "Public key is required")
        @Size(max = 64, message = "Public key must not exceed 64 characters")
        String publicKey,

        @NotBlank(message = "Key signature is required")
        @Size(max = 128, message = "Key signature must not exceed 128 characters")
        String signature
) {
}
