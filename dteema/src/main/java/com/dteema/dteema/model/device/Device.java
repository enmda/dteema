package com.dteema.dteema.model.device;

import com.dteema.dteema.model.User;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.util.UUID;

// Public keys only
@Entity
@Table(name = "user_devices")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Device {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    private String name;

    // Curve25519
    @Column(name = "identity_key", nullable = false, updatable = false)
    private String identityKey;

    // Ed25519
    @Column(name = "signing_key", nullable = false, updatable = false)
    private String signingKey;

    @Column(name = "fallback_key_id", nullable = false)
    private String fallbackKeyId;

    @Column(name = "fallback_key", nullable = false)
    private String fallbackKey;

    @Column(name = "fallback_key_signature", nullable = false)
    private String fallbackKeySignature;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;
}
