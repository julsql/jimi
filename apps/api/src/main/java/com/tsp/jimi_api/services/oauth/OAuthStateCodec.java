package com.tsp.jimi_api.services.oauth;

import com.tsp.jimi_api.services.crypto.TokenCipher;
import org.json.JSONObject;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;

/**
 * Encodes/decodes the OAuth {@code state} parameter and drives PKCE — without
 * any server-side session store.
 *
 * <p>The state is an <em>encrypted</em> blob (via {@link TokenCipher}) carrying
 * the {@code userId}, the PKCE {@code code_verifier} and an issue timestamp.
 * Because it is authenticated-encrypted, a tampered or forged state fails to
 * decrypt — so it doubles as CSRF protection — and because the verifier travels
 * inside it, the callback is fully stateless yet still does PKCE (S256).
 */
@Component
public class OAuthStateCodec {

    /** A state older than this is rejected (defends against replay). */
    private static final long MAX_AGE_SECONDS = 600;

    private final TokenCipher cipher;
    private final SecureRandom random = new SecureRandom();

    public OAuthStateCodec(final TokenCipher cipher) {
        this.cipher = cipher;
    }

    /** What to embed in the authorization URL. */
    public record IssuedState(String state, String codeChallenge) {
    }

    /**
     * What we recover on the callback. {@code returnUrl} is the client-supplied
     * URL to bounce back to once linked (native deep link or web origin); it may
     * be null, in which case the server falls back to its configured default.
     */
    public record StatePayload(String userId, String codeVerifier, String returnUrl) {
    }

    public IssuedState issue(final String userId, final String returnUrl) {
        String codeVerifier = randomUrlSafe();
        JSONObject payload = new JSONObject()
                .put("uid", userId)
                .put("cv", codeVerifier)
                .put("ts", Instant.now().getEpochSecond());
        if (returnUrl != null && !returnUrl.isBlank()) {
            payload.put("ru", returnUrl);
        }
        String state = cipher.encrypt(payload.toString());
        return new IssuedState(state, challengeFor(codeVerifier));
    }

    public StatePayload verify(final String state) {
        JSONObject payload = new JSONObject(cipher.decrypt(state));
        if (payload.has("p")) {
            throw new IllegalStateException("Not an OAuth state.");
        }
        long ts = payload.getLong("ts");
        if (Instant.now().getEpochSecond() - ts > MAX_AGE_SECONDS) {
            throw new IllegalStateException("OAuth state expired; please retry the connection.");
        }
        String returnUrl = payload.has("ru") ? payload.optString("ru", null) : null;
        return new StatePayload(payload.getString("uid"), payload.getString("cv"), returnUrl);
    }

    /**
     * Short-lived proof that the holder authenticated as {@code userId}. The OAuth
     * start URL is opened by a browser, which cannot send the client key header.
     */
    public String issueConnectTicket(final String userId) {
        return cipher.encrypt(new JSONObject()
                .put("p", "connect")
                .put("uid", userId)
                .put("ts", Instant.now().getEpochSecond())
                .toString());
    }

    /** Returns the userId of a valid ticket, throws otherwise. */
    public String verifyConnectTicket(final String ticket) {
        JSONObject payload = new JSONObject(cipher.decrypt(ticket));
        if (!"connect".equals(payload.optString("p"))
                || Instant.now().getEpochSecond() - payload.getLong("ts") > MAX_AGE_SECONDS) {
            throw new IllegalStateException("Invalid or expired connect ticket.");
        }
        return payload.getString("uid");
    }

    /** An authorization awaiting the confirmation of the install that started it. */
    public record PendingLink(String provider, String userId, String code, String codeVerifier) {
    }

    public String issuePending(final PendingLink link) {
        return cipher.encrypt(new JSONObject()
                .put("p", "link")
                .put("pr", link.provider())
                .put("uid", link.userId())
                .put("code", link.code())
                .put("cv", link.codeVerifier())
                .put("ts", Instant.now().getEpochSecond())
                .toString());
    }

    public PendingLink verifyPending(final String pending) {
        JSONObject payload = new JSONObject(cipher.decrypt(pending));
        if (!"link".equals(payload.optString("p"))
                || Instant.now().getEpochSecond() - payload.getLong("ts") > MAX_AGE_SECONDS) {
            throw new IllegalStateException("Invalid or expired pending connection.");
        }
        return new PendingLink(payload.getString("pr"), payload.getString("uid"),
                payload.getString("code"), payload.getString("cv"));
    }

    private String randomUrlSafe() {
        byte[] bytes = new byte[48];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String challengeFor(final String codeVerifier) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(codeVerifier.getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to compute PKCE challenge", e);
        }
    }
}
