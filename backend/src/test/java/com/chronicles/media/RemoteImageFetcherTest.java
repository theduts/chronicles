package com.chronicles.media;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RemoteImageFetcherTest {

    private HttpServer server;
    private int port;
    private final AtomicInteger hitCount = new AtomicInteger(0);

    @BeforeEach
    void setUp() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        port = server.getAddress().getPort();
        hitCount.set(0);
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("fetch returns bytes from 200 response, checks headers (no Cookie/Auth, Accept-Encoding: identity)")
    void fetch_success_verifiesHeaders() throws Exception {
        byte[] expectedBytes = new byte[1000];
        for (int i = 0; i < expectedBytes.length; i++) {
            expectedBytes[i] = (byte) (i % 128);
        }

        AtomicReference<String> acceptEncoding = new AtomicReference<>();
        AtomicBoolean hasCookie = new AtomicBoolean(false);
        AtomicBoolean hasAuth = new AtomicBoolean(false);

        server.createContext("/image.png", exchange -> {
            hitCount.incrementAndGet();
            acceptEncoding.set(exchange.getRequestHeaders().getFirst("Accept-Encoding"));
            hasCookie.set(exchange.getRequestHeaders().containsKey("Cookie"));
            hasAuth.set(exchange.getRequestHeaders().containsKey("Authorization"));

            exchange.sendResponseHeaders(200, expectedBytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(expectedBytes);
            }
        });
        server.start();

        OutboundPolicy testPolicy = new OutboundPolicy(
                Set.of(port),
                addr -> addr.isLoopbackAddress(),
                HostResolver.SYSTEM
        );
        RemoteImageFetcher fetcher = new RemoteImageFetcher(testPolicy);

        byte[] result = fetcher.fetch("http://127.0.0.1:" + port + "/image.png");
        assertThat(result).isEqualTo(expectedBytes);
        assertThat(hitCount.get()).isEqualTo(1);
        assertThat(acceptEncoding.get()).isEqualTo("identity");
        assertThat(hasCookie.get()).isFalse();
        assertThat(hasAuth.get()).isFalse();
    }

    @Test
    @DisplayName("fetch follows up to 3 redirects, and rejects 4 redirects")
    void fetch_redirectsChain_limit3() {
        server.createContext("/r1", exchange -> {
            hitCount.incrementAndGet();
            exchange.getResponseHeaders().set("Location", "/r2");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        server.createContext("/r2", exchange -> {
            hitCount.incrementAndGet();
            exchange.getResponseHeaders().set("Location", "/r3");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        server.createContext("/r3", exchange -> {
            hitCount.incrementAndGet();
            exchange.getResponseHeaders().set("Location", "/final.png");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        server.createContext("/final.png", exchange -> {
            hitCount.incrementAndGet();
            byte[] b = new byte[]{1, 2, 3};
            exchange.sendResponseHeaders(200, b.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(b);
            }
        });
        server.start();

        OutboundPolicy testPolicy = new OutboundPolicy(
                Set.of(port),
                addr -> addr.isLoopbackAddress(),
                HostResolver.SYSTEM
        );
        RemoteImageFetcher fetcher = new RemoteImageFetcher(testPolicy);

        // 3 redirects (r1 -> r2 -> r3 -> final.png) succeeds
        byte[] bytes = fetcher.fetch("http://127.0.0.1:" + port + "/r1");
        assertThat(bytes).containsExactly(1, 2, 3);
        assertThat(hitCount.get()).isEqualTo(4);

        // 4 redirects rejects
        server.createContext("/r0", exchange -> {
            exchange.getResponseHeaders().set("Location", "/r1");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });

        assertThatThrownBy(() -> fetcher.fetch("http://127.0.0.1:" + port + "/r0"))
                .isInstanceOf(RemoteImageFetchException.class)
                .hasMessageContaining("A importação passou do limite de 3 redirecionamentos.");
    }

    @Test
    @DisplayName("redirect to forbidden port or userinfo is rejected")
    void fetch_redirectsToForbiddenDestination_rejected() {
        server.createContext("/bad-port", exchange -> {
            exchange.getResponseHeaders().set("Location", "http://127.0.0.1:9999/image.png");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        server.createContext("/bad-userinfo", exchange -> {
            exchange.getResponseHeaders().set("Location", "http://user:pass@127.0.0.1:" + port + "/image.png");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        server.start();

        OutboundPolicy testPolicy = new OutboundPolicy(
                Set.of(port),
                addr -> addr.isLoopbackAddress(),
                HostResolver.SYSTEM
        );
        RemoteImageFetcher fetcher = new RemoteImageFetcher(testPolicy);

        assertThatThrownBy(() -> fetcher.fetch("http://127.0.0.1:" + port + "/bad-port"))
                .isInstanceOf(RemoteImageFetchException.class);

        assertThatThrownBy(() -> fetcher.fetch("http://127.0.0.1:" + port + "/bad-userinfo"))
                .isInstanceOf(RemoteImageFetchException.class);
    }

    @Test
    @DisplayName("production policy rejects local address before request reaches the server")
    void fetch_productionPolicy_rejectsLocalhostWithZeroHits() {
        server.createContext("/test", exchange -> {
            hitCount.incrementAndGet();
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();

        // Production policy (no extraAllowed)
        OutboundPolicy prodPolicy = new OutboundPolicy();
        RemoteImageFetcher fetcher = new RemoteImageFetcher(prodPolicy);

        assertThatThrownBy(() -> fetcher.fetch("http://127.0.0.1:" + port + "/test"))
                .isInstanceOf(RemoteImageFetchException.class);

        assertThat(hitCount.get()).isEqualTo(0);
    }

    @Test
    @DisplayName("body size limit: exact 5MB succeeds, 5MB + 1 byte rejects, Content-Length > 5MB rejects early")
    void fetch_bodySizeLimits() {
        int exactMax = (int) RemoteImageFetcher.MAX_BYTES; // 5_242_880
        byte[] exactBytes = new byte[exactMax];

        server.createContext("/exact.png", exchange -> {
            exchange.sendResponseHeaders(200, exactMax);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(exactBytes);
            }
        });

        server.createContext("/oversized.png", exchange -> {
            byte[] over = new byte[exactMax + 1];
            exchange.sendResponseHeaders(200, over.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(over);
            }
        });

        server.createContext("/large-header.png", exchange -> {
            exchange.sendResponseHeaders(200, 6000000);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(new byte[100]);
                os.flush();
                try {
                    Thread.sleep(500);
                } catch (InterruptedException ignored) {
                }
            }
        });
        server.start();

        OutboundPolicy testPolicy = new OutboundPolicy(
                Set.of(port),
                addr -> addr.isLoopbackAddress(),
                HostResolver.SYSTEM
        );
        RemoteImageFetcher fetcher = new RemoteImageFetcher(testPolicy);

        byte[] downloaded = fetcher.fetch("http://127.0.0.1:" + port + "/exact.png");
        assertThat(downloaded.length).isEqualTo(exactMax);

        assertThatThrownBy(() -> fetcher.fetch("http://127.0.0.1:" + port + "/oversized.png"))
                .isInstanceOf(RemoteImageFetchException.class)
                .hasMessageContaining("A imagem deve ter no máximo 5 MB.");

        assertThatThrownBy(() -> fetcher.fetch("http://127.0.0.1:" + port + "/large-header.png"))
                .isInstanceOf(RemoteImageFetchException.class)
                .hasMessageContaining("A imagem deve ter no máximo 5 MB.");
    }

    @Test
    @DisplayName("slowloris / slow response aborts within callTimeout")
    void fetch_slowResponse_abortsWithinCallTimeout() {
        server.createContext("/slow", exchange -> {
            exchange.sendResponseHeaders(200, 1000);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(new byte[]{1, 2, 3});
                os.flush();
                Thread.sleep(15000); // sleep mid-body
            } catch (Exception ignored) {}
        });
        server.start();

        OutboundPolicy testPolicy = new OutboundPolicy(
                Set.of(port),
                addr -> addr.isLoopbackAddress(),
                HostResolver.SYSTEM
        );
        RemoteImageFetcher fastTimeoutFetcher = new RemoteImageFetcher(testPolicy, Duration.ofSeconds(1));

        assertThatThrownBy(() -> fastTimeoutFetcher.fetch("http://127.0.0.1:" + port + "/slow"))
                .isInstanceOf(RemoteImageFetchException.class)
                .hasMessageContaining("Não foi possível baixar a imagem desse endereço.");
    }

    @Test
    @DisplayName("final status 404 or 500 rejects with standard error message")
    void fetch_errorStatusCodes_rejected() {
        server.createContext("/not-found", exchange -> {
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
        });
        server.createContext("/server-error", exchange -> {
            exchange.sendResponseHeaders(500, -1);
            exchange.close();
        });
        server.start();

        OutboundPolicy testPolicy = new OutboundPolicy(
                Set.of(port),
                addr -> addr.isLoopbackAddress(),
                HostResolver.SYSTEM
        );
        RemoteImageFetcher fetcher = new RemoteImageFetcher(testPolicy);

        assertThatThrownBy(() -> fetcher.fetch("http://127.0.0.1:" + port + "/not-found"))
                .isInstanceOf(RemoteImageFetchException.class)
                .hasMessageContaining("Não foi possível baixar a imagem desse endereço.");

        assertThatThrownBy(() -> fetcher.fetch("http://127.0.0.1:" + port + "/server-error"))
                .isInstanceOf(RemoteImageFetchException.class)
                .hasMessageContaining("Não foi possível baixar a imagem desse endereço.");
    }

    @Test
    @DisplayName("DNS rebinding attack is prevented by OkHttp DNS hook and server is never hit")
    void fetch_dnsRebinding_prevented() throws Exception {
        server.createContext("/rebind", exchange -> {
            hitCount.incrementAndGet();
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();

        AtomicInteger resolutionCount = new AtomicInteger(0);
        HostResolver rebindResolver = host -> {
            int count = resolutionCount.incrementAndGet();
            try {
                if (count == 1) {
                    return List.of(InetAddress.getByName("8.8.8.8"));
                } else {
                    return List.of(InetAddress.getByName("127.0.0.1"));
                }
            } catch (UnknownHostException e) {
                throw new RuntimeException(e);
            }
        };

        // Policy allows port 80/443 and only public IPs
        OutboundPolicy rebindPolicy = new OutboundPolicy(
                Set.of(80, 443),
                addr -> false,
                rebindResolver
        );
        RemoteImageFetcher fetcher = new RemoteImageFetcher(rebindPolicy);

        assertThatThrownBy(() -> fetcher.fetch("http://rebind-test.com/rebind"))
                .isInstanceOf(RemoteImageFetchException.class);

        assertThat(hitCount.get()).isEqualTo(0);
    }
}
