package com.dteema.dteema.dto.device;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Set;
import java.util.UUID;

public record ClaimKeysRequest(
        @NotEmpty(message = "At least one device ID is required")
        @Size(max = 20, message = "At most 20 device IDs are allowed")
        Set<@NotNull(message = "Device ID must not be null") UUID> deviceIds
) {
}
