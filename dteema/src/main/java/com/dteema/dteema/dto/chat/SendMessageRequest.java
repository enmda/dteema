package com.dteema.dteema.dto.chat;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

/** One message, encrypted separately for every other device in the chat. */
public record SendMessageRequest(
        @NotNull(message = "Message ID is required")
        UUID messageId,

        @NotEmpty(message = "At least one envelope is required")
        @Size(max = 20, message = "At most 20 envelopes are allowed")
        List<@NotNull(message = "Envelope must not be null") @Valid EnvelopeRequest> envelopes
) {
}
