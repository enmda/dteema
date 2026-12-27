package com.dteema.dteema.repository;

import com.dteema.dteema.model.device.OneTimeKey;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface OneTimeKeyRepository extends JpaRepository<OneTimeKey, UUID> {

    long countByDeviceId(UUID deviceId);

    @Query("select k.keyId from OneTimeKey k where k.device.id = :deviceId")
    Set<String> findKeyIdsByDeviceId(@Param("deviceId") UUID deviceId);

    /** Locks one key; keys being claimed by other requests are skipped, so no key is handed out twice. */
    @Query(value = """
            SELECT * FROM device_one_time_keys WHERE device_id = :deviceId
            LIMIT 1 FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    Optional<OneTimeKey> lockNext(@Param("deviceId") UUID deviceId);

    @Modifying
    @Query("delete from OneTimeKey k where k.device.id = :deviceId")
    void deleteAllByDeviceId(@Param("deviceId") UUID deviceId);
}
