package com.chronicles.media;

import okhttp3.HttpUrl;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;

@Component
public class OutboundPolicy {

    public static final String DEFAULT_REJECTION_MESSAGE =
            "Endereço não permitido para importação. Use um link público http ou https.";

    private static final Pattern OKHTTP_IP_LITERAL =
            Pattern.compile("([0-9a-fA-F]*:[0-9a-fA-F:.]*)|([\\d.]+)");

    private final Set<Integer> allowedPorts;
    private final Predicate<InetAddress> extraAllowed;
    private final HostResolver resolver;

    public OutboundPolicy() {
        this(Set.of(80, 443), addr -> false, HostResolver.SYSTEM);
    }

    public OutboundPolicy(Set<Integer> allowedPorts, Predicate<InetAddress> extraAllowed, HostResolver resolver) {
        this.allowedPorts = allowedPorts != null ? allowedPorts : Set.of(80, 443);
        this.extraAllowed = extraAllowed != null ? extraAllowed : addr -> false;
        this.resolver = resolver != null ? resolver : HostResolver.SYSTEM;
    }

    public HttpUrl validateUrl(String raw) {
        if (raw == null) {
            throw new RemoteImageFetchException(DEFAULT_REJECTION_MESSAGE);
        }
        HttpUrl url = HttpUrl.parse(raw);
        if (url == null) {
            throw new RemoteImageFetchException(DEFAULT_REJECTION_MESSAGE);
        }

        String scheme = url.scheme();
        if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
            throw new RemoteImageFetchException(DEFAULT_REJECTION_MESSAGE);
        }

        int schemeSep = raw.indexOf("://");
        if (schemeSep > 0) {
            int hostStart = schemeSep + 3;
            if (hostStart >= raw.length() || raw.charAt(hostStart) == '/' || raw.charAt(hostStart) == ':' || raw.charAt(hostStart) == '?') {
                throw new RemoteImageFetchException(DEFAULT_REJECTION_MESSAGE);
            }
        }

        if (!url.username().isEmpty() || !url.password().isEmpty()) {
            throw new RemoteImageFetchException(DEFAULT_REJECTION_MESSAGE);
        }

        String host = url.host();
        if (host == null || host.isEmpty()) {
            throw new RemoteImageFetchException(DEFAULT_REJECTION_MESSAGE);
        }

        if (!allowedPorts.contains(url.port())) {
            throw new RemoteImageFetchException(DEFAULT_REJECTION_MESSAGE);
        }

        if (isIpLiteral(host)) {
            try {
                InetAddress addr;
                if (host.contains(":")) {
                    addr = InetAddress.getByName(host);
                } else {
                    addr = parseNumericIpLiteral(host);
                    if (addr == null) {
                        // Matches OkHttp's numeric literal regex but is not a valid IPv4 address (e.g. 1.2.3.4.5, 127.0.0.1., 1..2).
                        // Reject immediately without falling back to DNS resolution.
                        throw new RemoteImageFetchException(DEFAULT_REJECTION_MESSAGE);
                    }
                }

                if (!isAllowedAddress(addr)) {
                    throw new RemoteImageFetchException(DEFAULT_REJECTION_MESSAGE);
                }
            } catch (UnknownHostException e) {
                throw new RemoteImageFetchException(DEFAULT_REJECTION_MESSAGE);
            }
        }

        return url;
    }

    public boolean isAllowedAddress(InetAddress a) {
        if (a == null) {
            return false;
        }
        if (extraAllowed.test(a)) {
            return true;
        }

        byte[] raw = a.getAddress();
        if (raw.length == 16) {
            // Check for IPv4-mapped (::ffff:0:0/96) and IPv4-compatible (::/96)
            boolean first10Zero = true;
            for (int i = 0; i < 10; i++) {
                if (raw[i] != 0) {
                    first10Zero = false;
                    break;
                }
            }
            if (first10Zero) {
                if ((raw[10] & 0xFF) == 0xFF && (raw[11] & 0xFF) == 0xFF) {
                    byte[] ipv4 = new byte[]{raw[12], raw[13], raw[14], raw[15]};
                    return isAllowedIpv4(ipv4);
                }
                if (raw[10] == 0 && raw[11] == 0) {
                    byte[] ipv4 = new byte[]{raw[12], raw[13], raw[14], raw[15]};
                    return isAllowedIpv4(ipv4);
                }
            }
            return isAllowedIpv6(raw);
        } else if (raw.length == 4) {
            return isAllowedIpv4(raw);
        }
        return false;
    }

    public List<InetAddress> resolvePublicOnly(String host) throws UnknownHostException {
        List<InetAddress> addresses = resolver.resolve(host);
        if (addresses == null || addresses.isEmpty()) {
            throw new UnknownHostException("Endereço não permitido");
        }
        for (InetAddress addr : addresses) {
            if (!isAllowedAddress(addr)) {
                throw new UnknownHostException("Endereço não permitido");
            }
        }
        return addresses;
    }

    private boolean isIpLiteral(String host) {
        return OKHTTP_IP_LITERAL.matcher(host).matches();
    }

    private InetAddress parseNumericIpLiteral(String host) {
        if (host.startsWith(".") || host.endsWith(".") || host.contains("..")) {
            return null;
        }

        String[] parts = host.split("\\.", -1);
        if (parts.length > 4 || parts.length == 0) {
            return null;
        }

        long[] values = new long[parts.length];
        for (int i = 0; i < parts.length; i++) {
            String p = parts[i];
            if (p.isEmpty()) {
                return null;
            }
            try {
                if (p.startsWith("0") && p.length() > 1) {
                    values[i] = Long.parseLong(p, 8);
                } else {
                    values[i] = Long.parseLong(p, 10);
                }
            } catch (NumberFormatException e) {
                return null;
            }
        }

        long val;
        switch (parts.length) {
            case 1 -> { // 32-bit DWORD (e.g. 2130706433, 0)
                val = values[0];
                if (val < 0 || val > 0xFFFFFFFFL) return null;
            }
            case 2 -> { // a.b (a: 8-bit, b: 24-bit, e.g. 127.1)
                if (values[0] < 0 || values[0] > 0xFFL || values[1] < 0 || values[1] > 0xFFFFFFL) return null;
                val = (values[0] << 24) | values[1];
            }
            case 3 -> { // a.b.c (a: 8-bit, b: 8-bit, c: 16-bit)
                if (values[0] < 0 || values[0] > 0xFFL || values[1] < 0 || values[1] > 0xFFL || values[2] < 0 || values[2] > 0xFFFFL) return null;
                val = (values[0] << 24) | (values[1] << 16) | values[2];
            }
            case 4 -> { // a.b.c.d (four 8-bit octets)
                for (long v : values) {
                    if (v < 0 || v > 0xFFL) return null;
                }
                val = (values[0] << 24) | (values[1] << 16) | (values[2] << 8) | values[3];
            }
            default -> {
                return null;
            }
        }

        byte[] raw = new byte[]{
                (byte) ((val >> 24) & 0xFF),
                (byte) ((val >> 16) & 0xFF),
                (byte) ((val >> 8) & 0xFF),
                (byte) (val & 0xFF)
        };
        try {
            return InetAddress.getByAddress(raw);
        } catch (UnknownHostException e) {
            return null;
        }
    }

    private boolean isAllowedIpv4(byte[] raw) {
        int b0 = raw[0] & 0xFF;
        int b1 = raw[1] & 0xFF;
        int b2 = raw[2] & 0xFF;

        // 0.0.0.0/8
        if (b0 == 0) return false;
        // 10.0.0.0/8
        if (b0 == 10) return false;
        // 100.64.0.0/10 (100.64.0.0 to 100.127.255.255)
        if (b0 == 100 && (b1 & 0xC0) == 64) return false;
        // 127.0.0.0/8
        if (b0 == 127) return false;
        // 169.254.0.0/16
        if (b0 == 169 && b1 == 254) return false;
        // 172.16.0.0/12 (172.16.0.0 to 172.31.255.255)
        if (b0 == 172 && (b1 & 0xF0) == 16) return false;
        // 192.0.0.0/24
        if (b0 == 192 && b1 == 0 && b2 == 0) return false;
        // 192.168.0.0/16
        if (b0 == 192 && b1 == 168) return false;
        // 198.18.0.0/15 (198.18.0.0 to 198.19.255.255)
        if (b0 == 198 && (b1 & 0xFE) == 18) return false;
        // 224.0.0.0/4 (multicast)
        if ((b0 & 0xF0) == 224) return false;
        // 240.0.0.0/4 (reserved)
        if ((b0 & 0xF0) == 240) return false;

        return true;
    }

    private boolean isAllowedIpv6(byte[] raw) {
        // :: (unspecified)
        boolean allZero = true;
        for (byte b : raw) {
            if (b != 0) {
                allZero = false;
                break;
            }
        }
        if (allZero) return false;

        // ::1 (loopback)
        boolean isLoopback = true;
        for (int i = 0; i < 15; i++) {
            if (raw[i] != 0) {
                isLoopback = false;
                break;
            }
        }
        if (isLoopback && raw[15] == 1) return false;

        // fc00::/7 (unique local)
        if ((raw[0] & 0xFE) == 0xFC) return false;

        // fe80::/10 (link-local)
        if ((raw[0] & 0xFF) == 0xFE && (raw[1] & 0xC0) == 0x80) return false;

        // ff00::/8 (multicast)
        if ((raw[0] & 0xFF) == 0xFF) return false;

        // 64:ff9b::/96 (NAT64 prefix)
        if (raw[0] == 0x00 && raw[1] == 0x64 && (raw[2] & 0xFF) == 0xFF && (raw[3] & 0xFF) == 0x9B) {
            boolean zeroes = true;
            for (int i = 4; i < 12; i++) {
                if (raw[i] != 0) {
                    zeroes = false;
                    break;
                }
            }
            if (zeroes) return false;
        }

        // 2002::/16 (6to4)
        if ((raw[0] & 0xFF) == 0x20 && (raw[1] & 0xFF) == 0x02) return false;

        return true;
    }
}
