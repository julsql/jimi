package com.tsp.jimi_api.services.calendar.caldav;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CalDavUrlGuardTest {

    private final CalDavUrlGuard guard = new CalDavUrlGuard();

    @Test
    void refusesNonHttpsAndInternalTargets() {
        for (String url : new String[] {"http://93.184.216.34/", "https://127.0.0.1/", "https://localhost/",
                "https://10.0.0.5/", "https://172.16.3.4/", "https://192.168.1.1/", "https://100.64.0.1/",
                "https://169.254.169.254/latest/", "https://0.0.0.0/", "https://[::1]/", "https://[fd00::1]/",
                "https://[fe80::1]/", "https://[::ffff:127.0.0.1]/", "https://[64:ff9b::a00:1]/",
                "https://[2002:a00:1::]/", "https://user@93.184.216.34/", "file:///etc/passwd"}) {
            assertThatThrownBy(() -> guard.check(URI.create(url))).as(url)
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void acceptsPublicAddresses() {
        assertThatCode(() -> guard.check(URI.create("https://93.184.216.34/dav/"))).doesNotThrowAnyException();
        assertThatCode(() -> guard.check(URI.create("https://[2606:4700::1111]/"))).doesNotThrowAnyException();
    }

    @Test
    void theHttpClientRefusesAnAddressThatChangedAfterTheCheck() {
        AtomicInteger lookups = new AtomicInteger();
        CalDavUrlGuard rebinding = new CalDavUrlGuard(host -> new InetAddress[] {InetAddress.getByName(
                lookups.getAndIncrement() == 0 ? "93.184.216.34" : "127.0.0.1")},
                CalDavUrlGuard::isPublic, true);

        assertThatThrownBy(() -> new CalDavClient(rebinding)
                .validate(new CalDavCredentials("https://rebind.test/dav", "u", "p")))
                .hasMessageContaining(CalDavUrlGuard.REFUSED);
        assertThat(lookups).hasValue(2);
    }

    @Test
    void sendsPropfind_andDoesNotFollowRedirects() throws IOException {
        List<String> received = new ArrayList<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            received.add(exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath());
            boolean redirect = exchange.getRequestURI().getPath().startsWith("/moved");
            if (redirect) {
                exchange.getResponseHeaders().set("Location", "/internal/");
            }
            exchange.sendResponseHeaders(redirect ? 302 : 207, -1);
            exchange.close();
        });
        server.start();
        try {
            CalDavClient client = new CalDavClient(
                    new CalDavUrlGuard(InetAddress::getAllByName, address -> true, false));
            String base = "http://127.0.0.1:" + server.getAddress().getPort();

            assertThat(client.validate(new CalDavCredentials(base + "/dav", "u", "p"))).isTrue();
            assertThatThrownBy(() -> client.validate(new CalDavCredentials(base + "/moved", "u", "p")))
                    .hasMessageContaining("302");
            assertThat(received).containsExactly("PROPFIND /dav/", "PROPFIND /moved/");
        } finally {
            server.stop(0);
        }
    }
}
