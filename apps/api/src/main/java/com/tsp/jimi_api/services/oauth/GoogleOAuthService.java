package com.tsp.jimi_api.services.oauth;

import com.tsp.jimi_api.configurations.GoogleOAuthProperties;
import com.tsp.jimi_api.services.CalendarAccountService;
import com.tsp.jimi_api.services.oauth.GoogleTokenClient.TokenResponse;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Drives the Google OAuth 2.0 authorization-code flow (with PKCE).
 *
 * <ol>
 *   <li>{@link #authorizationUrl} builds the consent URL the app opens.</li>
 *   <li>Google redirects back to our callback; {@link #handleCallback} exchanges
 *       bounces the user back into the app with the pending authorization.</li>
 *   <li>The app confirms it; {@link #completeLink} exchanges the code for tokens
 *       and stores them encrypted.</li>
 * </ol>
 *
 * <p>We request {@code access_type=offline} + {@code prompt=consent} so Google
 * returns a refresh token, and only the {@code calendar.events} scope.
 */
@Service
public class GoogleOAuthService {

    private final GoogleOAuthProperties props;
    private final OAuthStateCodec stateCodec;
    private final GoogleTokenClient tokenClient;
    private final CalendarAccountService accounts;
    private final OAuthReturnPolicy returnPolicy;

    public GoogleOAuthService(final GoogleOAuthProperties props,
                              final OAuthStateCodec stateCodec,
                              final GoogleTokenClient tokenClient,
                              final CalendarAccountService accounts,
                              final OAuthReturnPolicy returnPolicy) {
        this.props = props;
        this.stateCodec = stateCodec;
        this.tokenClient = tokenClient;
        this.accounts = accounts;
        this.returnPolicy = returnPolicy;
    }

    public boolean isConfigured() {
        return props.isConfigured();
    }

    public String authorizationUrl(final String userId, final String returnUrl) {
        OAuthStateCodec.IssuedState issued = stateCodec.issue(userId, returnUrl);
        return UriComponentsBuilder.fromUriString(props.getAuthUri())
                .queryParam("client_id", props.getClientId())
                .queryParam("redirect_uri", props.getRedirectUri())
                .queryParam("response_type", "code")
                .queryParam("scope", props.getScope())
                .queryParam("access_type", "offline")
                .queryParam("prompt", "consent")
                .queryParam("include_granted_scopes", "true")
                .queryParam("state", issued.state())
                .queryParam("code_challenge", issued.codeChallenge())
                .queryParam("code_challenge_method", "S256")
                .encode()
                .toUriString();
    }

    /**
     * Nothing is linked here: the browser landing on the callback may not be the
     * one that started the flow. The install has to confirm with its client key.
     */
    public String handleCallback(final String code, final String state) {
        OAuthStateCodec.StatePayload payload = stateCodec.verify(state);
        String pending = stateCodec.issuePending(new OAuthStateCodec.PendingLink(
                CalendarAccountService.GOOGLE, payload.userId(), code, payload.codeVerifier()));
        return returnPolicy.resolvePending(payload.returnUrl(), props.getAppReturnUrl(), pending);
    }

    /** Exchanges the code and links the account; the caller has checked the owner. */
    public void completeLink(final OAuthStateCodec.PendingLink link) {
        TokenResponse tokens = tokenClient.exchangeCode(link.code(), link.codeVerifier());

        // We intentionally request only the minimal `calendar.events` scope,
        // which does NOT grant access to the Calendars.Get metadata endpoint —
        // so we don't look up the account email here (it would 403). The event
        // CRUD endpoints are fully covered by this scope.
        accounts.link(link.userId(), CalendarAccountService.GOOGLE, tokens, null);
    }

    /** Error/fallback return when there is no valid state (e.g. user denied). */
    public String appReturn(final String status) {
        return returnPolicy.resolve(null, props.getAppReturnUrl(), status);
    }
}
