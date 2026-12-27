package com.dteema.dteema.service;

import com.dteema.dteema.dto.chat.EnvelopeRequest;
import com.dteema.dteema.dto.chat.EnvelopeResponse;
import com.dteema.dteema.dto.chat.SendMessageRequest;
import com.dteema.dteema.exception.DeviceListMismatchException;
import com.dteema.dteema.exception.GlobalException;
import com.dteema.dteema.exception.ValidationException;
import com.dteema.dteema.model.User;
import com.dteema.dteema.model.chatting.MessageEnvelope;
import com.dteema.dteema.model.chatting.Session;
import com.dteema.dteema.model.device.Device;
import com.dteema.dteema.repository.DeviceRepository;
import com.dteema.dteema.repository.MessageEnvelopeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Stores and hands over encrypted messages. It never sees their content. */
@Service
@RequiredArgsConstructor
public class MessageService {

    private static final int MAX_PENDING_PAGE = 100;

    private final ChatService chatService;
    private final DeviceService deviceService;
    private final DeviceRepository deviceRepository;
    private final MessageEnvelopeRepository messageEnvelopeRepository;

    /** The envelopes to deliver now, by recipient device. Empty when the message was already stored. */
    public record SentMessage(Instant createdAt, Map<UUID, EnvelopeResponse> envelopes) {
    }

    @Transactional
    public SentMessage send(UUID sessionId, User sender, UUID senderDeviceId, SendMessageRequest request) {
        Session session = chatService.getSessionForParticipant(sessionId, sender);
        Device senderDevice = deviceService.getActiveDevice(senderDeviceId, sender);

        // The client may resend after losing the connection before it got the confirmation.
        Optional<MessageEnvelope> alreadyStored = messageEnvelopeRepository
                .findFirstBySenderDeviceIdAndMessageId(senderDeviceId, request.messageId());
        if (alreadyStored.isPresent()) {
            return new SentMessage(alreadyStored.get().getCreatedAt(), Map.of());
        }

        Map<UUID, Device> recipients = deviceRepository.findActiveBySessionId(sessionId).stream()
                .filter(device -> !device.getId().equals(senderDeviceId))
                .collect(Collectors.toMap(Device::getId, device -> device));
        if (recipients.values().stream().allMatch(device -> device.getUser().getId().equals(sender.getId()))) {
            throw new GlobalException(HttpStatus.CONFLICT, "The other person has no device in this chat yet");
        }
        requireExactRecipients(request.envelopes(), recipients.keySet());

        List<MessageEnvelope> envelopes = request.envelopes().stream()
                .map(envelope -> MessageEnvelope.builder()
                        .messageId(request.messageId())
                        .session(session)
                        .senderDevice(senderDevice)
                        .recipientDevice(recipients.get(envelope.deviceId()))
                        .type(envelope.type())
                        .ciphertext(envelope.ciphertext())
                        .build())
                .toList();

        // Flush so Hibernate fills in createdAt before it is returned.
        Map<UUID, EnvelopeResponse> stored = new HashMap<>();
        for (MessageEnvelope envelope : messageEnvelopeRepository.saveAllAndFlush(envelopes)) {
            stored.put(envelope.getRecipientDevice().getId(), toResponse(envelope));
        }
        return new SentMessage(envelopes.getFirst().getCreatedAt(), stored);
    }

    @Transactional(readOnly = true)
    public List<EnvelopeResponse> getPending(UUID deviceId, int limit, User user) {
        deviceService.getActiveDevice(deviceId, user);
        int safeLimit = Math.min(Math.max(limit, 1), MAX_PENDING_PAGE);

        return messageEnvelopeRepository.findPending(deviceId, Limit.of(safeLimit))
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public void acknowledge(UUID deviceId, Set<UUID> envelopeIds, User user) {
        deviceService.getActiveDevice(deviceId, user);
        messageEnvelopeRepository.deleteReceived(deviceId, envelopeIds);
    }

    /** Without this check, a device missing from the sender's list would silently never get the message. */
    private void requireExactRecipients(List<EnvelopeRequest> envelopes, Set<UUID> recipientIds) {
        Set<UUID> addressed = envelopes.stream().map(EnvelopeRequest::deviceId).collect(Collectors.toSet());
        if (addressed.size() != envelopes.size()) {
            throw new ValidationException("Only one envelope per device is allowed");
        }
        if (!addressed.equals(recipientIds)) {
            Set<UUID> missing = new HashSet<>(recipientIds);
            missing.removeAll(addressed);
            Set<UUID> unknown = new HashSet<>(addressed);
            unknown.removeAll(recipientIds);
            throw new DeviceListMismatchException(missing, unknown);
        }
    }

    private EnvelopeResponse toResponse(MessageEnvelope envelope) {
        Device senderDevice = envelope.getSenderDevice();
        return EnvelopeResponse.builder()
                .id(envelope.getId())
                .messageId(envelope.getMessageId())
                .sessionId(envelope.getSession().getId())
                .senderId(senderDevice.getUser().getId())
                .senderUsername(senderDevice.getUser().getUsername())
                .senderDeviceId(senderDevice.getId())
                .senderIdentityKey(senderDevice.getIdentityKey())
                .type(envelope.getType())
                .ciphertext(envelope.getCiphertext())
                .createdAt(envelope.getCreatedAt())
                .build();
    }
}
