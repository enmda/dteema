package com.dteema.dteema.dto.chat;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record EnvelopeRequest(
        @NotNull(message = "Device ID is required")
        UUID deviceId,

        @NotNull(message = "Envelope type is required")
        @Min(value = 0, message = "Envelope type must be 0 or 1")
        @Max(value = 1, message = "Envelope type must be 0 or 1")
        Integer type,

        @NotBlank(message = "Ciphertext is required")
        @Size(max = 16384, message = "Ciphertext must not exceed 16384 characters")
        @Pattern(regexp = "[A-Za-z0-9+/]*={0,2}", message = "Ciphertext must be base64")
        String ciphertext
) {
}
