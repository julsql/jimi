package com.tsp.jimi_api.services.oauth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.List;

/**
 * Builds the URL the user's browser/app is bounced to after an OAuth callback.
 *
 * <p>The client supplies its own return target: the native deep link
 * ({@code jimi://connected}) or the web app ({@code https://…/connected}). The
 * redirect carries the pending authorization, so only those two are honoured:
 * anyone else's URL could collect it and complete the link in their own account.
 * Anything else falls back to the server's configured default.
 */
@Component
public class OAuthReturnPolicy {

    private static final String APP_SCHEME = "jimi";

    private final List<String> webOrigins;

    public OAuthReturnPolicy(@Value("${cors.allowed-origins}") final String[] webOrigins) {
        this.webOrigins = List.of(webOrigins);
    }

    /**
     * @param requested client-supplied return URL (may be null/blank/untrusted)
     * @param fallback  the server's configured default (e.g. app-return-url)
     * @param status    "pending" or "error"
     * @return the safe return URL with {@code ?status=...} appended
     */
    public String resolve(final String requested, final String fallback, final String status) {
        return returnTo(requested, fallback, status).build().toUriString();
    }

    /** Same, carrying the authorization the app has to confirm (URL-safe). */
    public String resolvePending(final String requested, final String fallback, final String pending) {
        return returnTo(requested, fallback, "pending")
                .queryParam("pending", pending)
                .build()
                .toUriString();
    }

    private UriComponentsBuilder returnTo(final String requested, final String fallback,
                                          final String status) {
        String base = isAcceptable(requested) ? requested : fallback;
        return UriComponentsBuilder.fromUriString(base).queryParam("status", status);
    }

    private boolean isAcceptable(final String url) {
        if (url == null || url.isBlank()) {
            return false;
        }
        try {
            URI uri = URI.create(url);
            return APP_SCHEME.equals(uri.getScheme())
                    || webOrigins.contains(uri.getScheme() + "://" + uri.getRawAuthority());
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
