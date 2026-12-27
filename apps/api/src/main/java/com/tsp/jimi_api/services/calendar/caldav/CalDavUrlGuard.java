package com.tsp.jimi_api.services.calendar.caldav;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.function.Predicate;

/**
 * The CalDAV URL is typed by the user and fetched by the server: only https to
 * public addresses is allowed, so it cannot be used to reach the internal
 * network (SSRF). {@link #resolve} is also the HTTP client's DNS resolver, so
 * the address checked is the address connected to (no DNS rebinding).
 */
@Component
public class CalDavUrlGuard {

    static final String REFUSED = "The CalDAV URL must be a public https address.";

    /** Name resolution, replaceable in tests. */
    interface Lookup {
        InetAddress[] lookup(String host) throws UnknownHostException;
    }

    private final Lookup lookup;
    private final Predicate<InetAddress> allowed;
    private final boolean httpsOnly;

    @Autowired
    public CalDavUrlGuard() {
        this(InetAddress::getAllByName, CalDavUrlGuard::isPublic, true);
    }

    CalDavUrlGuard(final Lookup lookup, final Predicate<InetAddress> allowed, final boolean httpsOnly) {
        this.lookup = lookup;
        this.allowed = allowed;
        this.httpsOnly = httpsOnly;
    }

    public void check(final URI uri) {
        if (httpsOnly && !"https".equalsIgnoreCase(uri.getScheme())
                || uri.getHost() == null || uri.getRawUserInfo() != null) {
            throw new IllegalArgumentException(REFUSED);
        }
        try {
            resolve(uri.getHost());
        } catch (UnknownHostException e) {
            throw new IllegalArgumentException(REFUSED);
        }
    }

    /** Resolves {@code host}, refusing it if any of its addresses is not allowed. */
    public InetAddress[] resolve(final String host) throws UnknownHostException {
        InetAddress[] addresses = lookup.lookup(host);
        for (InetAddress address : addresses) {
            if (!allowed.test(address)) {
                throw new UnknownHostException(REFUSED);
            }
        }
        return addresses;
    }

    static boolean isPublic(final InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress()) {
            return false;
        }
        byte[] b = address.getAddress();
        int a = b[0] & 0xff;
        int second = b[1] & 0xff;
        int third = b[2] & 0xff;
        if (address instanceof Inet4Address) {
            return !(a == 0 || a >= 224
                    || a == 100 && second >= 64 && second < 128
                    || a == 192 && second == 0 && (third == 0 || third == 2)
                    || a == 192 && second == 88 && third == 99
                    || a == 198 && (second == 18 || second == 19)
                    || a == 198 && second == 51 && third == 100
                    || a == 203 && second == 0 && third == 113);
        }
        // IPv6: global unicast (2000::/3) only, minus the ranges that are reserved
        // or embed an IPv4 address (2001::/23, 2001:db8::/32, 6to4 2002::/16).
        return (a & 0xe0) == 0x20
                && !(a == 0x20 && second == 0x01 && (third < 0x02 || third == 0x0d && (b[3] & 0xff) == 0xb8))
                && !(a == 0x20 && second == 0x02);
    }
}
