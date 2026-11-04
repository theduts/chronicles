package com.chronicles.media;

import okhttp3.HttpUrl;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OutboundPolicyTest {

    private final OutboundPolicy policy = new OutboundPolicy();

    @Test
    @DisplayName("validateUrl accepts valid http and https URLs on ports 80/443")
    void validateUrl_acceptsValidPublicUrls() {
        HttpUrl u1 = policy.validateUrl("http://example.com/a.png");
        assertThat(u1.scheme()).isEqualTo("http");
        assertThat(u1.port()).isEqualTo(80);

        HttpUrl u2 = policy.validateUrl("https://example.com:443/a.png");
        assertThat(u2.scheme()).isEqualTo("https");
        assertThat(u2.port()).isEqualTo(443);

        HttpUrl u3 = policy.validateUrl("http://example.com:80/a.png");
        assertThat(u3.scheme()).isEqualTo("http");
        assertThat(u3.port()).isEqualTo(80);
    }

    @Test
    @DisplayName("validateUrl rejects schemes other than http/https, userinfo, empty host, or non-allowed ports")
    void validateUrl_rejectsInvalidUrls() {
        String[] invalidUrls = {
                "file:///etc/passwd",
                "ftp://x/",
                "gopher://x/",
                "http://user:pass@example.com/",
                "http://example.com:8080/",
                "https://example.com:444/",
                "http:///nohost",
                "not-a-valid-url"
        };

        for (String url : invalidUrls) {
            org.assertj.core.api.Assertions.assertThatCode(() -> policy.validateUrl(url))
                    .as("Testing URL: " + url)
                    .isInstanceOf(RemoteImageFetchException.class)
                    .hasMessageContaining("Endereço não permitido para importação. Use um link público http ou https.");
        }
    }

    @Test
    @DisplayName("validateUrl on IP literals rejects without calling HostResolver")
    void validateUrl_rejectsIpLiteralsDirectly() {
        AtomicBoolean resolverCalled = new AtomicBoolean(false);
        OutboundPolicy customPolicy = new OutboundPolicy(
                Set.of(80, 443),
                addr -> false,
                host -> {
                    resolverCalled.set(true);
                    return List.of(InetAddress.getByName(host));
                }
        );

        String[] literals = {
                "http://127.0.0.1/",
                "http://[::1]/",
                "http://169.254.169.254/latest/meta-data",
                "http://2130706433/x",
                "http://127.1/x",
                "http://0/x",
                "http://2852039166/x",
                "http://010.0.0.1/x",
                "http://0127.0.0.1/x",
                "http://0127.1/x",
                "http://0100.0.0.1/x",
                "http://0177.0.0.1/x",
                "http://1.2.3.4.5/x",
                "http://127.0.0.1./x",
                "http://1..2/x"
        };

        for (String lit : literals) {
            resolverCalled.set(false);
            assertThatThrownBy(() -> customPolicy.validateUrl(lit))
                    .isInstanceOf(RemoteImageFetchException.class);
            assertThat(resolverCalled.get()).isFalse();
        }
    }

    @Test
    @DisplayName("validateUrl accepts valid strict public IPv4 literal")
    void validateUrl_acceptsStrictPublicIpLiteral() {
        HttpUrl url = policy.validateUrl("http://93.184.216.34/a.png");
        assertThat(url.host()).isEqualTo("93.184.216.34");
        assertThat(url.port()).isEqualTo(80);
    }

    @Test
    @DisplayName("isAllowedAddress correctly blocks all CIDRs in the blocklist and edge cases")
    void isAllowedAddress_blocklistAndEdges() throws Exception {
        // Blocked representatives
        String[] blocked = {
                "0.0.0.1",
                "10.0.0.1",
                "100.64.0.0",       // edge 100.64/10 start
                "100.127.255.255",  // edge 100.64/10 end
                "127.0.0.1",
                "169.254.169.254",
                "172.16.0.0",       // edge 172.16/12 start
                "172.31.255.255",   // edge 172.16/12 end
                "192.0.0.1",
                "192.168.1.1",
                "198.18.0.1",
                "224.0.0.1",
                "240.0.0.1",
                "255.255.255.255",
                "::",
                "::1",
                "fc00::1",
                "fe80::1",
                "ff02::1",
                "64:ff9b::1",
                "2002:c000:0201::"
        };

        for (String ip : blocked) {
            InetAddress addr = InetAddress.getByName(ip);
            assertThat(policy.isAllowedAddress(addr))
                    .as("Expected " + ip + " to be blocked")
                    .isFalse();
        }

        // IPv4-mapped IPv6
        InetAddress mappedPrivate1 = InetAddress.getByName("::ffff:10.0.0.1");
        assertThat(policy.isAllowedAddress(mappedPrivate1)).isFalse();

        InetAddress mappedPrivate2 = InetAddress.getByName("::ffff:127.0.0.1");
        assertThat(policy.isAllowedAddress(mappedPrivate2)).isFalse();

        // Allowed edges and public addresses
        String[] allowed = {
                "100.63.255.255",   // edge 100.64/10 before
                "172.15.255.255",   // edge 172.16/12 before
                "8.8.8.8",
                "1.1.1.1",
                "2606:4700::1111"
        };

        for (String ip : allowed) {
            InetAddress addr = InetAddress.getByName(ip);
            assertThat(policy.isAllowedAddress(addr))
                    .as("Expected " + ip + " to be allowed")
                    .isTrue();
        }
    }

    @Test
    @DisplayName("resolvePublicOnly rejects entire host if any IP is disallowed or list is empty")
    void resolvePublicOnly_enforcesPublicOnly() throws Exception {
        InetAddress publicIp = InetAddress.getByName("8.8.8.8");
        InetAddress privateIp = InetAddress.getByName("10.0.0.5");

        // Single public IP succeeds
        OutboundPolicy okPolicy = new OutboundPolicy(Set.of(80, 443), addr -> false, host -> List.of(publicIp));
        List<InetAddress> res = okPolicy.resolvePublicOnly("example.com");
        assertThat(res).containsExactly(publicIp);

        // Mixed public and private IP rejects entire host
        OutboundPolicy mixedPolicy = new OutboundPolicy(Set.of(80, 443), addr -> false, host -> List.of(publicIp, privateIp));
        assertThatThrownBy(() -> mixedPolicy.resolvePublicOnly("evil-rebind.com"))
                .isInstanceOf(UnknownHostException.class)
                .hasMessageContaining("Endereço não permitido");

        // Empty resolution rejects
        OutboundPolicy emptyPolicy = new OutboundPolicy(Set.of(80, 443), addr -> false, host -> List.of());
        assertThatThrownBy(() -> emptyPolicy.resolvePublicOnly("empty.com"))
                .isInstanceOf(UnknownHostException.class)
                .hasMessageContaining("Endereço não permitido");
    }
}
