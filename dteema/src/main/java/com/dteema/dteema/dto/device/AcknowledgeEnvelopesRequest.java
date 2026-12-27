package com.dteema.dteema.dto.device;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Set;
import java.util.UUID;

public record AcknowledgeEnvelopesRequest(
        @NotEmpty(message = "At least one envelope ID is required")
        @Size(max = 100, message = "At most 100 envelope IDs are allowed")
        Set<@NotNull(message = "Envelope ID must not be null") UUID> envelopeIds
) {
}
