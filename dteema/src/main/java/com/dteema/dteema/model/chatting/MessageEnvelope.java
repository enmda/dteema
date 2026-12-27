package com.dteema.dteema.model.chatting;

import com.dteema.dteema.model.device.Device;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.util.UUID;

/**
 * A message encrypted for one recipient device. The server cannot read it, and deletes it once
 * that device confirms it was received.
 */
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

    /** Chosen by the sender and shared by all envelopes of the same message. */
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

    /** Olm message type: 0 starts an encrypted session, 1 continues one. */
    @Column(nullable = false)
    private int type;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String ciphertext;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
}
