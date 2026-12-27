package com.tsp.jimi_api.repositories;

import com.tsp.jimi_api.entities.AppUser;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/**
 * Tracks anonymous users' last activity for data-retention purges.
 */
@Repository
public interface AppUserRepository extends CrudRepository<AppUser, String> {

    /** Users not seen since {@code threshold} — candidates for deletion. */
    List<AppUser> findByLastSeenAtBefore(Instant threshold);

    /** Sets the client key hash if nobody did yet; returns the rows updated. */
    /**
     * Creates the user or refreshes its last activity in one statement: a read
     * then a write fails on MariaDB when the row changes in between.
     */
    @Transactional
    @Modifying
    @Query("INSERT INTO AppUser (userId, firstSeenAt, lastSeenAt) VALUES (:userId, :now, :now) "
            + "ON CONFLICT (userId) DO UPDATE SET lastSeenAt = :now")
    void recordActivity(@Param("userId") String userId, @Param("now") Instant now);

    @Transactional
    @Modifying
    @Query("UPDATE AppUser u SET u.secretHash = :hash WHERE u.userId = :userId AND u.secretHash IS NULL")
    int claim(@Param("userId") String userId, @Param("hash") String hash);

    @Modifying
    @Query("DELETE FROM AppUser u WHERE u.userId = :userId")
    int deleteByUserId(@Param("userId") String userId);
}
