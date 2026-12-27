package com.dteema.dteema.repository;

import com.dteema.dteema.model.chatting.MessageEnvelope;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MessageEnvelopeRepository extends JpaRepository<MessageEnvelope, UUID> {

    Optional<MessageEnvelope> findFirstBySenderDeviceIdAndMessageId(UUID senderDeviceId, UUID messageId);

    @Query("""
            select e from MessageEnvelope e join fetch e.senderDevice d join fetch d.user
            where e.recipientDevice.id = :deviceId
            order by e.createdAt, e.id
            """)
    List<MessageEnvelope> findPending(@Param("deviceId") UUID deviceId, Limit limit);

    @Modifying
    @Query("delete from MessageEnvelope e where e.recipientDevice.id = :deviceId and e.id in :ids")
    void deleteReceived(@Param("deviceId") UUID deviceId, @Param("ids") Collection<UUID> ids);

    @Modifying
    @Query("delete from MessageEnvelope e where e.recipientDevice.id = :deviceId")
    void deleteAllByRecipientDeviceId(@Param("deviceId") UUID deviceId);
}
