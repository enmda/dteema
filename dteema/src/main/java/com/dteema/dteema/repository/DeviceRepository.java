package com.dteema.dteema.repository;

import com.dteema.dteema.model.device.Device;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DeviceRepository extends JpaRepository<Device, UUID> {

    Optional<Device> findByIdAndUserIdAndRevokedAtIsNull(UUID id, UUID userId);

    List<Device> findByUserIdAndRevokedAtIsNullOrderByCreatedAtAsc(UUID userId);

    long countByUserIdAndRevokedAtIsNull(UUID userId);

    @Query("""
            select d from Device d join fetch d.user
            where d.revokedAt is null
              and d.user.id in (select p.user.id from SessionParticipant p where p.session.id = :sessionId)
            """)
    List<Device> findActiveBySessionId(@Param("sessionId") UUID sessionId);
}
