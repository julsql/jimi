package com.tsp.jimi_api.services.calendar.caldav;

import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.http.io.support.ClassicRequestBuilder;
import org.apache.hc.core5.util.Timeout;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

/**
 * Thin HTTP layer over a CalDAV calendar <em>collection</em>. Uses Apache
 * HttpClient: the JDK client behind {@code RestTemplate} rejects the CalDAV verbs
 * (PROPFIND, REPORT).
 *
 * <p>Auth is HTTP Basic (username + app-specific password); there is no token
 * to refresh. Each method takes the {@link CalDavCredentials} so the client
 * stays stateless and unit-friendly.
 */
@Component
public class CalDavClient {


    private final CalDavUrlGuard guard;
    private final CloseableHttpClient http;

    public CalDavClient(final CalDavUrlGuard guard) {
        this.guard = guard;
        this.http = httpClient(guard);
    }

    // No redirects (they could point inside the network) and guarded resolution.
    private static CloseableHttpClient httpClient(final CalDavUrlGuard guard) {
        DnsResolver resolver = new DnsResolver() {
            @Override
            public InetAddress[] resolve(final String host) throws UnknownHostException {
                return guard.resolve(host);
            }

            @Override
            public String resolveCanonicalHostname(final String host) {
                return host;
            }
        };
        return HttpClients.custom()
                .disableRedirectHandling()
                .setConnectionManager(PoolingHttpClientConnectionManagerBuilder.create()
                        .setDnsResolver(resolver)
                        .setDefaultConnectionConfig(ConnectionConfig.custom()
                                .setConnectTimeout(Timeout.ofSeconds(10))
                                .setSocketTimeout(Timeout.ofSeconds(20))
                                .build())
                        .build())
                .build();
    }

    /** Sends one request and returns the body; anything but a 2xx throws. */
    private String send(final String url, final String method, final HttpHeaders headers,
                        final String body) {
        URI uri = URI.create(url.replace(" ", "%20"));
        guard.check(uri);
        ClassicRequestBuilder request = ClassicRequestBuilder.create(method).setUri(uri);
        headers.forEach((name, values) -> values.stream()
                .filter(value -> !HttpHeaders.CONTENT_TYPE.equalsIgnoreCase(name))
                .forEach(value -> request.addHeader(name, value)));
        if (body != null) {
            request.setEntity(body, ContentType.parse(String.valueOf(headers.getContentType())));
        }
        try {
            return http.execute(request.build(), response -> {
                if (response.getCode() / 100 != 2) {
                    throw new IOException("CalDAV server answered " + response.getCode() + ".");
                }
                return response.getEntity() == null
                        ? "" : EntityUtils.toString(response.getEntity(), StandardCharsets.UTF_8);
            });
        } catch (IOException e) {
            throw new UncheckedIOException(e.getMessage(), e);
        }
    }

    /**
     * Validates credentials by issuing a {@code PROPFIND Depth: 0} against the
     * collection URL. Returns true on any 2xx response, throws otherwise.
     */
    public boolean validate(final CalDavCredentials creds) {
        HttpHeaders headers = baseHeaders(creds);
        headers.set("Depth", "0");
        String body = """
                <?xml version="1.0" encoding="utf-8"?>
                <d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/></d:prop></d:propfind>""";
        send(creds.collectionUrl(), "PROPFIND", xml(headers), body);
        return true;
    }

    /**
     * Runs a {@code calendar-query REPORT} with a VEVENT time-range filter and
     * returns the raw multistatus XML body (containing the matched .ics data).
     */
    public String reportTimeRange(final CalDavCredentials creds,
                                  final String startUtc, final String endUtc) {
        HttpHeaders headers = baseHeaders(creds);
        headers.set("Depth", "1");
        String body = """
                <?xml version="1.0" encoding="utf-8"?>
                <c:calendar-query xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav">
                  <d:prop><d:getetag/><c:calendar-data/></d:prop>
                  <c:filter>
                    <c:comp-filter name="VCALENDAR">
                      <c:comp-filter name="VEVENT">
                        <c:time-range start="%s" end="%s"/>
                      </c:comp-filter>
                    </c:comp-filter>
                  </c:filter>
                </c:calendar-query>""".formatted(startUtc, endUtc);
        return send(creds.collectionUrl(), "REPORT", xml(headers), body);
    }

    /** PUTs an iCalendar document to {@code <collection>/<uid>.ics}. */
    public void put(final CalDavCredentials creds, final String uid, final String ical) {
        HttpHeaders headers = baseHeaders(creds);
        headers.setContentType(MediaType.parseMediaType("text/calendar; charset=utf-8"));
        send(resourceUrl(creds, uid), "PUT", headers, ical);
    }

    /** GETs the raw .ics for an event. */
    public String get(final CalDavCredentials creds, final String uid) {
        return send(resourceUrl(creds, uid), "GET", baseHeaders(creds), null);
    }

    /** DELETEs {@code <collection>/<uid>.ics}. */
    public void delete(final CalDavCredentials creds, final String uid) {
        send(resourceUrl(creds, uid), "DELETE", baseHeaders(creds), null);
    }

    private String resourceUrl(final CalDavCredentials creds, final String uid) {
        String id = uid.endsWith(".ics") ? uid : uid + ".ics";
        return creds.collectionUrl() + id;
    }

    private HttpHeaders baseHeaders(final CalDavCredentials creds) {
        HttpHeaders headers = new HttpHeaders();
        String token = Base64.getEncoder().encodeToString(
                (creds.username() + ":" + creds.password()).getBytes(StandardCharsets.UTF_8));
        headers.set(HttpHeaders.AUTHORIZATION, "Basic " + token);
        headers.setAccept(List.of(MediaType.ALL));
        return headers;
    }

    private HttpHeaders xml(final HttpHeaders headers) {
        headers.setContentType(MediaType.parseMediaType("application/xml; charset=utf-8"));
        return headers;
    }
}
