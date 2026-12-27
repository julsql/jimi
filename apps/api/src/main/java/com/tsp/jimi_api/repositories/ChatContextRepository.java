package com.tsp.jimi_api.repositories;

import com.tsp.jimi_api.entities.ChatContext;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Stores the rolling per-user conversation memory (one row per user).
 */
@Repository
public interface ChatContextRepository extends CrudRepository<ChatContext, String> {

    /** Creates or replaces a user's memory in one statement, safe under concurrency. */
    @Transactional
    @Modifying
    @Query("INSERT INTO ChatContext (userId, historyJson, updatedAt) VALUES (:userId, :history, :now) "
            + "ON CONFLICT (userId) DO UPDATE SET historyJson = :history, updatedAt = :now")
    void upsert(@Param("userId") String userId, @Param("history") String historyJson,
                @Param("now") Instant now);

    @Transactional
    @Modifying
    @Query("DELETE FROM ChatContext c WHERE c.userId = :userId")
    int deleteByUserId(@Param("userId") String userId);

    /** Drops conversation memory not updated since {@code threshold}. */
    @Transactional
    @Modifying
    @Query("DELETE FROM ChatContext c WHERE c.updatedAt < :threshold")
    int deleteByUpdatedAtBefore(@Param("threshold") Instant threshold);
}
