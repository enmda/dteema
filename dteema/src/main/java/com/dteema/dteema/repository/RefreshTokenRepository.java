package com.dteema.dteema.repository;

import com.dteema.dteema.model.RefreshToken;
import com.dteema.dteema.model.User;
import com.dteema.dteema.model.device.Device;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;

@Repository
public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    Optional<RefreshToken> findByToken(String token);

    @Modifying
    @Query("DELETE FROM RefreshToken rt WHERE rt.user = ?1 AND rt.expiryDate < ?2")
    void deleteExpiredTokensOfUser(User user, Instant now);

    @Modifying
    @Query("DELETE FROM RefreshToken rt WHERE rt.device = ?1")
    void deleteByDevice(Device device);

    @Modifying
    @Query("DELETE FROM RefreshToken rt WHERE rt.expiryDate < ?1")
    int deleteExpiredTokens(Instant now);
}