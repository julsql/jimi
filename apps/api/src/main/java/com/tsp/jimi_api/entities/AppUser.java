package com.tsp.jimi_api.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Minimal record of an anonymous app user, used only for data lifecycle:
 * {@code last_seen_at} is refreshed on every request so a scheduled job can
 * purge users (and all their data) after a period of inactivity.
 *
 * <p>Holds no PII — the opaque app-generated userId, two timestamps and the hash
 * of the install's client key.
 */
@Entity
@Table(name = "app_user")
public class AppUser {

    @Id
    @Column(name = "user_id", length = 255)
    private String userId;

    @Column(name = "first_seen_at", nullable = false)
    private Instant firstSeenAt;

    @Column(name = "last_seen_at", nullable = false)
    private Instant lastSeenAt;

    /**
     * SHA-256 of the client key; null until claimed. Not updatable through the
     * entity, so an activity refresh can never overwrite it — only
     * {@code AppUserRepository.claim} writes it.
     */
    @Column(name = "secret_hash", length = 64, updatable = false)
    private String secretHash;

    public AppUser() {
    }

    public AppUser(final String userId, final Instant now) {
        this.userId = userId;
        this.firstSeenAt = now;
        this.lastSeenAt = now;
    }

    public String getUserId() {
        return userId;
    }

    public String getSecretHash() {
        return secretHash;
    }

    public void setSecretHash(final String secretHash) {
        this.secretHash = secretHash;
    }

    public Instant getFirstSeenAt() {
        return firstSeenAt;
    }

    public Instant getLastSeenAt() {
        return lastSeenAt;
    }

    public void setLastSeenAt(final Instant lastSeenAt) {
        this.lastSeenAt = lastSeenAt;
    }
}
