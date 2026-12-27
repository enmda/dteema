package com.dteema.dteema.service;

import com.dteema.dteema.exception.RefreshTokenException;
import com.dteema.dteema.model.RefreshToken;
import com.dteema.dteema.model.User;
import com.dteema.dteema.model.device.Device;
import com.dteema.dteema.repository.RefreshTokenRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RefreshTokenService {

    @Value("${jwt.refresh.expiration}")
    private Long refreshTokenDurationMs;

    private final RefreshTokenRepository refreshTokenRepository;


    public Optional<RefreshToken> findByToken(String token) {
        return refreshTokenRepository.findByToken(token);
    }


    /** Each login gets its own token, so a user can stay logged in on several devices. */
    @Transactional
    public RefreshToken createRefreshToken(User user, Device device, String deviceInfo, String ipAddress) {
        refreshTokenRepository.deleteExpiredTokensOfUser(user, Instant.now());
        if (device != null) {
            refreshTokenRepository.deleteByDevice(device);
        }

        RefreshToken refreshToken = RefreshToken.builder()
                .user(user)
                .device(device)
                .token(UUID.randomUUID().toString())
                .expiryDate(Instant.now().plusMillis(refreshTokenDurationMs))
                .deviceInfo(deviceInfo)
                .ipAddress(ipAddress)
                .build();

        return refreshTokenRepository.save(refreshToken);
    }

    public RefreshToken verifyExpiration(RefreshToken token) {
        if (token.isExpired()) {
            refreshTokenRepository.delete(token);
            throw new RefreshTokenException("Refresh token was expired. Please make a new login request");
        }
        return token;
    }


    public void delete(RefreshToken token) {
        refreshTokenRepository.delete(token);
    }

    @Transactional
    public int deleteExpiredTokens() {
        return refreshTokenRepository.deleteExpiredTokens(Instant.now());
    }
}
