package com.tsp.jimi_api.services;

import com.tsp.jimi_api.repositories.AppUserRepository;
import org.springframework.stereotype.Service;

import java.time.Instant;

/**
 * Records that a user was active, so inactive users can be purged later.
 */
@Service
public class UserActivityService {

    private final AppUserRepository repository;

    public UserActivityService(final AppUserRepository repository) {
        this.repository = repository;
    }

    /** Marks {@code userId} as seen now (creates the row on first contact). */
    public void touch(final String userId) {
        if (userId == null || userId.isBlank()) {
            return;
        }
        repository.recordActivity(userId, Instant.now());
    }
}
