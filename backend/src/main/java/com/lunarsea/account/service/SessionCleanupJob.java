package com.lunarsea.account.service;

import com.lunarsea.account.repository.UserSessionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Removes expired bearer sessions that were not revoked explicitly. Login also
 * performs the same cleanup lazily, so this job mainly bounds table growth for
 * inactive installations.
 */
@Component
public class SessionCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(SessionCleanupJob.class);

    private final UserSessionRepository sessionRepository;

    public SessionCleanupJob(UserSessionRepository sessionRepository) {
        this.sessionRepository = sessionRepository;
    }

    @Scheduled(fixedDelay = 3_600_000L, initialDelay = 60_000L)
    @Transactional
    public void purgeExpiredSessions() {
        int removed = sessionRepository.deleteExpired(Instant.now());
        if (removed > 0) {
            log.info("Purged {} expired account session(s)", removed);
        }
    }
}
