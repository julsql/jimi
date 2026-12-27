package com.tsp.jimi_api.services.auth;

import com.tsp.jimi_api.entities.AppUser;
import com.tsp.jimi_api.repositories.AppUserRepository;
import com.tsp.jimi_api.repositories.ChatContextRepository;
import com.tsp.jimi_api.repositories.ConversationRepository;
import com.tsp.jimi_api.services.CalendarAccountService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;

/**
 * Proves a caller owns a userId: each install holds a random secret, sent in the
 * {@value #HEADER} header; only its SHA-256 is stored (the secret is high-entropy,
 * so a slow password hash would add nothing).
 *
 * <p>The first key presented for a userId claims it (trust on first use). Because
 * an account created before this existed could be claimed by someone else who
 * learnt its userId, claiming drops the linked calendars and the conversation
 * memory: the owner reconnects once, an intruder never reaches the real calendar.
 */
@Service
public class UserAuthService {

    public static final String HEADER = "X-Jimi-Key";

    /** Shared probe id used by the apps at startup: holds no one's data, never claimed. */
    static final String HEALTHCHECK_USER_ID = "__healthcheck__";

    private static final int MIN_KEY_LENGTH = 32;
    private static final int MAX_KEY_LENGTH = 200;

    private final AppUserRepository users;
    private final ChatContextRepository contexts;
    private final ConversationRepository conversations;
    private final CalendarAccountService accounts;

    public UserAuthService(final AppUserRepository users,
                           final ChatContextRepository contexts,
                           final ConversationRepository conversations,
                           final CalendarAccountService accounts) {
        this.users = users;
        this.contexts = contexts;
        this.conversations = conversations;
        this.accounts = accounts;
    }

    /** Throws unless {@code key} owns {@code userId}, claiming it if nobody does yet. */
    public void require(final String userId, final String key) {
        if (HEALTHCHECK_USER_ID.equals(userId)
                || key == null || key.length() < MIN_KEY_LENGTH || key.length() > MAX_KEY_LENGTH) {
            throw new UnauthorizedException();
        }
        String hash = sha256(key);
        String stored = storedHash(userId);
        if (stored == null) {
            claim(userId, hash);
        } else if (!matches(stored, hash)) {
            throw new UnauthorizedException();
        }
    }

    /**
     * Access to the legacy local agenda (legacy /chat and GET /agenda). Apps
     * installed before the client key send none: they keep working only while the
     * account is unclaimed and has no connected calendar.
     */
    public boolean allowsLegacy(final String userId, final String key) {
        if (HEALTHCHECK_USER_ID.equals(userId)) {
            return true;
        }
        if (key != null && !key.isBlank()) {
            require(userId, key);
            return true;
        }
        return storedHash(userId) == null && accounts.connectedProviders(userId).isEmpty();
    }

    private String storedHash(final String userId) {
        return users.findById(userId).map(AppUser::getSecretHash).orElse(null);
    }

    private void claim(final String userId, final String hash) {
        // Cleanup first: if it fails, the account stays unclaimed rather than exposed.
        accounts.unlinkAll(userId);
        conversations.deleteByUserId(userId);
        contexts.deleteByUserId(userId);
        if (!users.existsById(userId)) {
            try {
                users.save(new AppUser(userId, Instant.now()));
            } catch (DataIntegrityViolationException alreadyCreated) {
                // A concurrent request of the same client inserted the row first.
            }
        }
        if (users.claim(userId, hash) == 0) {
            String winner = storedHash(userId);
            if (winner == null || !matches(winner, hash)) {
                throw new UnauthorizedException();
            }
        }
    }

    private static boolean matches(final String a, final String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.US_ASCII),
                b.getBytes(StandardCharsets.US_ASCII));
    }

    private static String sha256(final String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
