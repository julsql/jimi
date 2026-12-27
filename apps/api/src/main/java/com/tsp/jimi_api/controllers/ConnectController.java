package com.tsp.jimi_api.controllers;

import com.tsp.jimi_api.global.Shared;
import com.tsp.jimi_api.records.CalDavConnectRequest;
import com.tsp.jimi_api.records.ConnectCompleteRequest;
import com.tsp.jimi_api.services.CalendarAccountService;
import com.tsp.jimi_api.services.CalendarProviderAvailability;
import com.tsp.jimi_api.services.calendar.caldav.CalDavAccountService;
import com.tsp.jimi_api.services.calendar.caldav.CalDavClient;
import com.tsp.jimi_api.services.calendar.caldav.CalDavCredentials;
import com.tsp.jimi_api.services.oauth.GoogleOAuthService;
import com.tsp.jimi_api.services.oauth.MicrosoftOAuthService;
import com.tsp.jimi_api.services.auth.UserAuthService;
import org.springframework.web.bind.annotation.RequestHeader;
import com.tsp.jimi_api.records.ConnectTicketRequest;
import com.tsp.jimi_api.services.oauth.OAuthStateCodec;
import io.swagger.v3.oas.annotations.Operation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.Map;

/**
 * Calendar account connection endpoints (OAuth + management).
 *
 * <ul>
 *   <li>{@code GET  /connect/google?ticket=} — 302 to Google's consent screen.</li>
 *   <li>{@code GET  /oauth/google/callback}  — Google redirects here; we link the
 *       account and 302 back into the app via its deep link.</li>
 *   <li>{@code GET  /connections?userId=}    — which providers the user has linked.</li>
 *   <li>{@code DELETE /connect/google?userId=} — revoke + unlink.</li>
 * </ul>
 */
@RestController
public class ConnectController {

    private static final Logger LOGGER = LoggerFactory.getLogger(ConnectController.class);

    private final GoogleOAuthService googleOAuth;
    private final MicrosoftOAuthService microsoftOAuth;
    private final CalendarAccountService accounts;
    private final CalDavAccountService calDavAccounts;
    private final CalDavClient calDavClient;
    private final CalendarProviderAvailability availability;

    private final UserAuthService auth;
    private final OAuthStateCodec stateCodec;

    public ConnectController(final UserAuthService auth, final OAuthStateCodec stateCodec,
                             final GoogleOAuthService googleOAuth,
                             final MicrosoftOAuthService microsoftOAuth,
                             final CalendarAccountService accounts,
                             final CalDavAccountService calDavAccounts,
                             final CalDavClient calDavClient,
                             final CalendarProviderAvailability availability) {
        this.auth = auth;
        this.stateCodec = stateCodec;
        this.googleOAuth = googleOAuth;
        this.microsoftOAuth = microsoftOAuth;
        this.accounts = accounts;
        this.calDavAccounts = calDavAccounts;
        this.calDavClient = calDavClient;
        this.availability = availability;
    }

    @Operation(summary = "Get a short-lived ticket to open /connect/{provider} in a browser.")
    @PostMapping(value = "/connect/ticket",
            consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> connectTicket(
            @RequestBody final ConnectTicketRequest request,
            @RequestHeader(value = UserAuthService.HEADER, required = false) final String key) {
        if (request == null || isBlank(request.userId())) {
            return Shared.raiseError("Connect failed.", "Incorrect or missing user id.", LOGGER);
        }
        auth.require(request.userId(), key);
        try {
            return ResponseEntity.ok(Map.of("ticket", stateCodec.issueConnectTicket(request.userId())));
        } catch (Exception e) {
            return Shared.raiseError("Connect failed.", "Calendar connection is not configured.", LOGGER);
        }
    }

    @Operation(summary = "Start linking the user's Google Calendar (redirects to Google consent).")
    @GetMapping("/connect/google")
    public ResponseEntity<?> connectGoogle(
            @RequestParam(value = "ticket", required = false) final String ticket,
            @RequestParam(value = "returnUrl", required = false) final String returnUrl) {
        String userId;
        try {
            userId = stateCodec.verifyConnectTicket(ticket);
        } catch (Exception e) {
            return Shared.raiseError("Connect failed.",
                    "Invalid or expired link. Update JIMI and try again.", LOGGER);
        }
        if (!availability.googleAvailable()) {
            return Shared.raiseError("Connect failed.",
                    "Google Calendar is unavailable (disabled or not configured on the server).",
                    LOGGER);
        }
        return ResponseEntity.status(HttpStatus.FOUND)
                .location(URI.create(googleOAuth.authorizationUrl(userId, returnUrl)))
                .build();
    }

    @Operation(summary = "OAuth callback for Google; returns to the app, which confirms the link.")
    @GetMapping("/oauth/google/callback")
    public ResponseEntity<?> googleCallback(
            @RequestParam(value = "code", required = false) final String code,
            @RequestParam(value = "state", required = false) final String state,
            @RequestParam(value = "error", required = false) final String error) {

        if (error != null || code == null || state == null) {
            LOGGER.warn("[oauth] google callback error={} hasCode={} hasState={}",
                    error, code != null, state != null);
            return redirect(googleOAuth.appReturn("error"));
        }
        try {
            return redirect(googleOAuth.handleCallback(code, state));
        } catch (Exception e) {
            LOGGER.warn("[oauth] google callback failed: {}", e.getMessage());
            return redirect(googleOAuth.appReturn("error"));
        }
    }

    @Operation(summary = "Confirm an OAuth authorization: only the install that started it can.")
    @PostMapping(value = "/connect/complete",
            consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> completeConnect(
            @RequestBody final ConnectCompleteRequest request,
            @RequestHeader(value = UserAuthService.HEADER, required = false) final String key) {
        if (request == null || isBlank(request.userId()) || isBlank(request.pending())) {
            return Shared.raiseError("Connect failed.", "Missing user id or pending connection.", LOGGER);
        }
        auth.require(request.userId(), key);
        try {
            OAuthStateCodec.PendingLink link = stateCodec.verifyPending(request.pending());
            if (!link.userId().equals(request.userId())) {
                return Shared.raiseError("Connect failed.",
                        "This connection was started by another user.", LOGGER);
            }
            if (CalendarAccountService.GOOGLE.equals(link.provider())) {
                googleOAuth.completeLink(link);
            } else {
                microsoftOAuth.completeLink(link);
            }
        } catch (Exception e) {
            LOGGER.warn("[oauth] completion failed: {}", e.getMessage());
            return Shared.raiseError("Connect failed.", "Could not link the calendar.", LOGGER);
        }
        return ResponseEntity.ok(Map.of("connected", true));
    }

    @Operation(summary = "List the calendar providers the user has connected.")
    @GetMapping(value = "/connections", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> connections(
            @RequestParam("userId") final String userId,
            @RequestHeader(value = UserAuthService.HEADER, required = false) final String key) {
        if (userId == null || userId.isBlank()) {
            return Shared.raiseError("Lookup failed.", "Incorrect or missing user id.", LOGGER);
        }
        auth.require(userId, key);
        return ResponseEntity.ok(Map.of("providers", accounts.connectedProviders(userId)));
    }

    @Operation(summary = "Disconnect (revoke + unlink) the user's Google Calendar.")
    @DeleteMapping(value = "/connect/google", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> disconnectGoogle(
            @RequestParam("userId") final String userId,
            @RequestHeader(value = UserAuthService.HEADER, required = false) final String key) {
        if (userId == null || userId.isBlank()) {
            return Shared.raiseError("Disconnect failed.", "Incorrect or missing user id.", LOGGER);
        }
        auth.require(userId, key);
        accounts.unlink(userId, CalendarAccountService.GOOGLE);
        return ResponseEntity.ok(Map.of("disconnected", true));
    }

    @Operation(summary = "Link a CalDAV calendar (Apple iCloud / Fastmail / Nextcloud) via Basic auth.")
    @PostMapping(value = "/connect/caldav",
            consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> connectCalDav(
            @RequestBody final CalDavConnectRequest request,
            @RequestHeader(value = UserAuthService.HEADER, required = false) final String key) {
        if (request == null || isBlank(request.userId())) {
            return Shared.raiseError("Connect failed.", "Incorrect or missing user id.", LOGGER);
        }
        auth.require(request.userId(), key);
        if (!availability.caldavAvailable()) {
            return Shared.raiseError("Connect failed.",
                    "CalDAV calendars are disabled on the server.", LOGGER);
        }
        if (isBlank(request.serverUrl()) || isBlank(request.username()) || isBlank(request.password())) {
            return Shared.raiseError("Connect failed.",
                    "serverUrl, username and password are all required.", LOGGER);
        }
        CalDavCredentials creds = new CalDavCredentials(
                request.serverUrl().trim(), request.username(), request.password());
        try {
            if (!calDavClient.validate(creds)) {
                return Shared.raiseError("Connect failed.",
                        "CalDAV server rejected the credentials or collection URL.", LOGGER);
            }
        } catch (Exception e) {
            return Shared.raiseError("Connect failed.",
                    "Could not reach the CalDAV collection: " + e.getMessage(), LOGGER);
        }
        calDavAccounts.link(request.userId(), creds);
        return ResponseEntity.ok(Map.of("connected", true));
    }

    @Operation(summary = "Disconnect (unlink) the user's CalDAV calendar.")
    @DeleteMapping(value = "/connect/caldav", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> disconnectCalDav(
            @RequestParam("userId") final String userId,
            @RequestHeader(value = UserAuthService.HEADER, required = false) final String key) {
        if (isBlank(userId)) {
            return Shared.raiseError("Disconnect failed.", "Incorrect or missing user id.", LOGGER);
        }
        auth.require(userId, key);
        calDavAccounts.unlink(userId);
        return ResponseEntity.ok(Map.of("disconnected", true));
    }

    private static boolean isBlank(final String s) {
        return s == null || s.isBlank();
    }

    private ResponseEntity<?> redirect(final String url) {
        return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(url)).build();
    }
}
