package com.dteema.dteema.service;

import com.dteema.dteema.dto.device.ChatDeviceResponse;
import com.dteema.dteema.dto.device.ClaimKeysRequest;
import com.dteema.dteema.dto.device.ClaimedKeyResponse;
import com.dteema.dteema.dto.device.DeviceResponse;
import com.dteema.dteema.dto.device.RegisterDeviceRequest;
import com.dteema.dteema.dto.device.SignedKeyRequest;
import com.dteema.dteema.dto.device.UploadKeysRequest;
import com.dteema.dteema.exception.GlobalException;
import com.dteema.dteema.exception.RefreshTokenException;
import com.dteema.dteema.model.RefreshToken;
import com.dteema.dteema.model.User;
import com.dteema.dteema.model.device.Device;
import com.dteema.dteema.model.device.OneTimeKey;
import com.dteema.dteema.repository.DeviceRepository;
import com.dteema.dteema.repository.MessageEnvelopeRepository;
import com.dteema.dteema.repository.OneTimeKeyRepository;
import com.dteema.dteema.repository.RefreshTokenRepository;
import com.dteema.dteema.security.KeyVerifier;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class DeviceService {

    // Every message is encrypted once per device, so this also limits the size of a message.
    private static final int MAX_DEVICES_PER_USER = 5;
    private static final int MAX_ONE_TIME_KEYS = 200;

    private final DeviceRepository deviceRepository;
    private final OneTimeKeyRepository oneTimeKeyRepository;
    private final MessageEnvelopeRepository messageEnvelopeRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final ChatService chatService;
    private final KeyVerifier keyVerifier;

    @Transactional
    public DeviceResponse register(RegisterDeviceRequest request, User user) {
        // Links the device to this login, so removing the device also logs it out.
        RefreshToken login = refreshTokenRepository.findByToken(request.refreshToken())
                .filter(token -> token.getUser().getId().equals(user.getId()) && !token.isExpired())
                .orElseThrow(() -> new RefreshTokenException("Refresh token is not valid"));

        if (deviceRepository.countByUserIdAndRevokedAtIsNull(user.getId()) >= MAX_DEVICES_PER_USER) {
            throw new GlobalException(HttpStatus.CONFLICT,
                    "You can have at most " + MAX_DEVICES_PER_USER + " devices. Remove one first");
        }

        keyVerifier.requireValidKey(request.identityKey());
        SignedKeyRequest fallbackKey = request.fallbackKey();
        requireValidSignature(request.signingKey(), fallbackKey);

        Device device = deviceRepository.save(Device.builder()
                .user(user)
                .name(request.name())
                .identityKey(request.identityKey())
                .signingKey(request.signingKey())
                .fallbackKeyId(fallbackKey.keyId())
                .fallbackKey(fallbackKey.publicKey())
                .fallbackKeySignature(fallbackKey.signature())
                .build());
        login.setDevice(device);
        addOneTimeKeys(device, request.oneTimeKeys());

        return toResponse(device);
    }

    @Transactional(readOnly = true)
    public List<DeviceResponse> getDevices(User user) {
        return deviceRepository.findByUserIdAndRevokedAtIsNullOrderByCreatedAtAsc(user.getId())
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public Device getActiveDevice(UUID deviceId, User user) {
        return deviceRepository.findByIdAndUserIdAndRevokedAtIsNull(deviceId, user.getId())
                .orElseThrow(() -> new GlobalException(HttpStatus.NOT_FOUND, "Device was not found"));
    }

    @Transactional
    public DeviceResponse uploadKeys(UUID deviceId, UploadKeysRequest request, User user) {
        Device device = getActiveDevice(deviceId, user);

        SignedKeyRequest fallbackKey = request.fallbackKey();
        if (fallbackKey != null) {
            requireValidSignature(device.getSigningKey(), fallbackKey);
            device.setFallbackKeyId(fallbackKey.keyId());
            device.setFallbackKey(fallbackKey.publicKey());
            device.setFallbackKeySignature(fallbackKey.signature());
        }
        addOneTimeKeys(device, request.oneTimeKeys());

        return toResponse(device);
    }

    /** Logs the device out and deletes its keys and undelivered messages. */
    @Transactional
    public void revoke(UUID deviceId, User user) {
        Device device = getActiveDevice(deviceId, user);
        device.setRevokedAt(Instant.now());
        deviceRepository.saveAndFlush(device);

        refreshTokenRepository.deleteByDevice(device);
        oneTimeKeyRepository.deleteAllByDeviceId(deviceId);
        messageEnvelopeRepository.deleteAllByRecipientDeviceId(deviceId);
    }

    @Transactional(readOnly = true)
    public List<ChatDeviceResponse> getChatDevices(UUID sessionId, User user) {
        chatService.getSessionForParticipant(sessionId, user);

        return deviceRepository.findActiveBySessionId(sessionId).stream()
                .map(device -> ChatDeviceResponse.builder()
                        .deviceId(device.getId())
                        .userId(device.getUser().getId())
                        .username(device.getUser().getUsername())
                        .identityKey(device.getIdentityKey())
                        .signingKey(device.getSigningKey())
                        .build())
                .toList();
    }

    /** Hands out one key per requested device, so the caller can start an encrypted session with it. */
    @Transactional
    public List<ClaimedKeyResponse> claimKeys(UUID sessionId, ClaimKeysRequest request, User user) {
        chatService.getSessionForParticipant(sessionId, user);

        List<Device> devices = deviceRepository.findActiveBySessionId(sessionId).stream()
                .filter(device -> request.deviceIds().contains(device.getId()))
                .toList();
        if (devices.size() != request.deviceIds().size()) {
            throw new GlobalException(HttpStatus.NOT_FOUND, "Device was not found in this chat");
        }

        return devices.stream().map(this::claimKey).toList();
    }

    private ClaimedKeyResponse claimKey(Device device) {
        ClaimedKeyResponse.ClaimedKeyResponseBuilder response = ClaimedKeyResponse.builder()
                .deviceId(device.getId())
                .identityKey(device.getIdentityKey())
                .signingKey(device.getSigningKey());

        return oneTimeKeyRepository.lockNext(device.getId())
                .map(key -> {
                    oneTimeKeyRepository.delete(key);
                    return response
                            .keyId(key.getKeyId())
                            .publicKey(key.getPublicKey())
                            .signature(key.getSignature())
                            .fallback(false)
                            .build();
                })
                .orElseGet(() -> response
                        .keyId(device.getFallbackKeyId())
                        .publicKey(device.getFallbackKey())
                        .signature(device.getFallbackKeySignature())
                        .fallback(true)
                        .build());
    }

    private void addOneTimeKeys(Device device, List<SignedKeyRequest> keys) {
        // Keys that are already stored are skipped, so a client can safely retry an upload.
        Set<String> knownKeyIds = oneTimeKeyRepository.findKeyIdsByDeviceId(device.getId());
        List<OneTimeKey> newKeys = new ArrayList<>();
        for (SignedKeyRequest key : keys) {
            requireValidSignature(device.getSigningKey(), key);
            if (knownKeyIds.add(key.keyId())) {
                newKeys.add(OneTimeKey.builder()
                        .device(device)
                        .keyId(key.keyId())
                        .publicKey(key.publicKey())
                        .signature(key.signature())
                        .build());
            }
        }
        if (knownKeyIds.size() > MAX_ONE_TIME_KEYS) {
            throw new GlobalException(HttpStatus.CONFLICT,
                    "A device can store at most " + MAX_ONE_TIME_KEYS + " one-time keys");
        }
        oneTimeKeyRepository.saveAllAndFlush(newKeys);
    }

    private void requireValidSignature(String signingKey, SignedKeyRequest key) {
        keyVerifier.requireValidSignature(signingKey, key.publicKey(), key.signature());
    }

    private DeviceResponse toResponse(Device device) {
        return DeviceResponse.builder()
                .id(device.getId())
                .name(device.getName())
                .identityKey(device.getIdentityKey())
                .signingKey(device.getSigningKey())
                .oneTimeKeyCount(oneTimeKeyRepository.countByDeviceId(device.getId()))
                .createdAt(device.getCreatedAt())
                .build();
    }
}
