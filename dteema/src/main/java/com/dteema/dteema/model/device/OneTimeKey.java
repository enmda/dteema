package com.dteema.dteema.model.device;

import jakarta.persistence.*;
import lombok.*;

import java.util.UUID;

/** A public key that is handed out once, to start one encrypted session, and then deleted. */
@Entity
@Table(name = "device_one_time_keys")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OneTimeKey {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "device_id", nullable = false)
    private Device device;

    @Column(name = "key_id", nullable = false)
    private String keyId;

    @Column(name = "public_key", nullable = false)
    private String publicKey;

    @Column(nullable = false)
    private String signature;
}
