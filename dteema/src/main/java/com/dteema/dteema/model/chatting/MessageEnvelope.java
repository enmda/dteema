package com.dteema.dteema.model.chatting;

import com.dteema.dteema.model.device.Device;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.util.UUID;

// Encrypted copy of a message for one device
@Entity
@Table(name = "message_envelopes")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MessageEnvelope {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    // Set by the sender
    @Column(name = "message_id", nullable = false)
    private UUID messageId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "session_id", nullable = false)
    private Session session;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sender_device_id", nullable = false)
    private Device senderDevice;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "recipient_device_id", nullable = false)
    private Device recipientDevice;

    // 0 = first message, 1 = normal
    @Column(nullable = false)
    private int type;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String ciphertext;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
}
