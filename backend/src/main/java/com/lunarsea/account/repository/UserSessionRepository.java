package com.lunarsea.account.repository;

import com.lunarsea.account.entity.UserSession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public interface UserSessionRepository extends JpaRepository<UserSession, String> {

    Optional<UserSession> findByTokenHashAndExpiresAtAfter(String tokenHash, Instant now);

    void deleteByTokenHash(String tokenHash);

    void deleteByUserIdAndTokenHashNot(Long userId, String tokenHash);

    @Modifying
    @Query("delete from UserSession session where session.expiresAt < :now")
    int deleteExpired(@Param("now") Instant now);
}
