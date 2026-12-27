package com.dteema.dteema.service;

import com.dteema.dteema.dto.auth.JwtResponse;
import com.dteema.dteema.dto.auth.LoginRequest;
import com.dteema.dteema.dto.auth.RefreshTokenRequest;
import com.dteema.dteema.dto.auth.RefreshTokenResponse;
import com.dteema.dteema.dto.auth.RegisterRequest;
import com.dteema.dteema.exception.GlobalException;
import com.dteema.dteema.exception.RefreshTokenException;
import com.dteema.dteema.model.RefreshToken;
import com.dteema.dteema.model.Role;
import com.dteema.dteema.model.User;
import com.dteema.dteema.model.device.Device;
import com.dteema.dteema.repository.UserRepository;
import com.dteema.dteema.security.JwtService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuthService {
    private static final String USERNAME_TAKEN = "Username is already taken";
    private static final String EMAIL_TAKEN = "Email is already in use";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final DeviceService deviceService;

    @Transactional
    public void register(RegisterRequest request, String deviceInfo, String ipAddress) {
        String username = normalize(request.getUsername());
        String email = normalize(request.getEmail());

        if (userRepository.existsByUsername(username)) {
            throw new GlobalException(HttpStatus.CONFLICT, USERNAME_TAKEN);
        }
        if (userRepository.existsByEmail(email)) {
            throw new GlobalException(HttpStatus.CONFLICT, EMAIL_TAKEN);
        }

        User user = User.builder()
                .username(username)
                .email(email)
                .password(passwordEncoder.encode(request.getPassword()))
                .roles(Set.of(Role.ROLE_USER))
                .enabled(true)
                .build();
        log.info("User created: Device info:{}\nIp address:{}",deviceInfo,ipAddress);

        // Simultaneous sign-ups can all pass the checks above, so the database constraint decides.
        try {
            userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException ex) {
            String cause = ex.getMostSpecificCause().getMessage();
            String message = cause != null && cause.contains("uk_user_email") ? EMAIL_TAKEN : USERNAME_TAKEN;
            throw new GlobalException(HttpStatus.CONFLICT, message);
        }
    }

    @Transactional
    public JwtResponse login(LoginRequest request, String deviceInfo, String ipAddress) {
        String username = normalize(request.getUsername());

        authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(username, request.getPassword())
        );

        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new GlobalException(HttpStatus.UNAUTHORIZED, "Invalid username or password"));

        Device device = request.getDeviceId() == null
                ? null
                : deviceService.getActiveDevice(request.getDeviceId(), user);

        RefreshToken refreshToken = refreshTokenService.createRefreshToken(
                user,
                device,
                deviceInfo,
                ipAddress
        );

        return toJwtResponse(user, refreshToken.getToken());
    }

    @Transactional
    public RefreshTokenResponse refreshToken(RefreshTokenRequest request) {
        RefreshToken refreshToken = refreshTokenService.findByToken(request.getRefreshToken())
                .map(refreshTokenService::verifyExpiration)
                .orElseThrow(() -> new RefreshTokenException("Refresh token is not found"));

        String accessToken = jwtService.generateAccessToken(refreshToken.getUser());

        return RefreshTokenResponse.builder()
                .accessToken(accessToken)
                .refreshToken(refreshToken.getToken())
                .build();
    }

    @Transactional
    public void logout(RefreshTokenRequest request) {
        refreshTokenService.findByToken(request.getRefreshToken())
                .ifPresent(refreshTokenService::delete);
    }

    private String normalize(String value) {
        return value.trim().toLowerCase(Locale.ROOT);
    }

    private JwtResponse toJwtResponse(User user, String refreshToken) {
        return JwtResponse.builder()
                .accessToken(jwtService.generateAccessToken(user))
                .refreshToken(refreshToken)
                .id(user.getId())
                .username(user.getUsername())
                .email(user.getEmail())
                .roles(user.getRoles())
                .build();
    }
}
