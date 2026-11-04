package com.chronicles.media;

import lombok.extern.slf4j.Slf4j;
import okhttp3.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.Socket;
import java.net.SocketAddress;
import java.time.Duration;
import javax.net.SocketFactory;

@Slf4j
@Component
public class RemoteImageFetcher {

    public static final int MAX_REDIRECTS = 3;
    public static final long MAX_BYTES = 5_242_880; // 5 MB

    private final OutboundPolicy policy;
    private final OkHttpClient client;

    @Autowired
    public RemoteImageFetcher(OutboundPolicy policy) {
        this(policy, Duration.ofSeconds(10));
    }

    public RemoteImageFetcher(OutboundPolicy policy, Duration callTimeout) {
        this.policy = policy;
        this.client = new OkHttpClient.Builder()
                .dns(policy::resolvePublicOnly)
                .socketFactory(new GuardedSocketFactory(SocketFactory.getDefault(), policy))
                .followRedirects(false)
                .followSslRedirects(false)
                .cookieJar(CookieJar.NO_COOKIES)
                .proxy(Proxy.NO_PROXY)
                .retryOnConnectionFailure(false)
                .connectTimeout(Duration.ofSeconds(3))
                .readTimeout(Duration.ofSeconds(5))
                .callTimeout(callTimeout != null ? callTimeout : Duration.ofSeconds(10))
                .build();
    }

    public byte[] fetch(String rawUrl) {
        HttpUrl current = policy.validateUrl(rawUrl);
        logHost(current.host());

        int redirectCount = 0;

        while (true) {
            Request request = new Request.Builder()
                    .url(current)
                    .header("Accept", "image/png, image/jpeg, image/webp")
                    .header("Accept-Encoding", "identity")
                    .header("User-Agent", "ChroniclesImageFetcher/1.0")
                    .build();

            Response response;
            try {
                response = client.newCall(request).execute();
            } catch (IOException e) {
                log.warn("Falha de rede ao baixar imagem: {}", e.getMessage());
                throw new RemoteImageFetchException("Não foi possível baixar a imagem desse endereço.");
            }

            try {
                int code = response.code();

                // Redirect handling (301, 302, 303, 307, 308)
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    redirectCount++;
                    if (redirectCount > MAX_REDIRECTS) {
                        throw new RemoteImageFetchException("A importação passou do limite de 3 redirecionamentos.");
                    }

                    String location = response.header("Location");
                    if (location == null || location.isBlank()) {
                        throw new RemoteImageFetchException("Não foi possível baixar a imagem desse endereço.");
                    }

                    HttpUrl next = current.resolve(location);
                    if (next == null) {
                        throw new RemoteImageFetchException("Não foi possível baixar a imagem desse endereço.");
                    }

                    current = policy.validateUrl(next.toString());
                    logHost(current.host());
                    continue;
                }

                // Check final response status
                if (!response.isSuccessful()) {
                    throw new RemoteImageFetchException("Não foi possível baixar a imagem desse endereço.");
                }

                ResponseBody body = response.body();
                if (body == null) {
                    throw new RemoteImageFetchException("Não foi possível baixar a imagem desse endereço.");
                }

                // Check Content-Length header before reading body
                long contentLength = body.contentLength();
                if (contentLength > MAX_BYTES) {
                    throw new RemoteImageFetchException("A imagem deve ter no máximo 5 MB.");
                }

                // Read body with limit
                try {
                    return readResponseBodyWithLimit(body);
                } catch (IOException e) {
                    log.warn("Falha ao ler corpo da imagem: {}", e.getMessage());
                    throw new RemoteImageFetchException("Não foi possível baixar a imagem desse endereço.");
                }
            } finally {
                try {
                    response.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private byte[] readResponseBodyWithLimit(ResponseBody body) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        long totalRead = 0;

        try (InputStream in = body.byteStream()) {
            while (true) {
                long remainingBeforeOverflow = (MAX_BYTES + 1) - totalRead;
                int toRead = (int) Math.min((long) buffer.length, remainingBeforeOverflow);
                if (toRead <= 0) {
                    throw new RemoteImageFetchException("A imagem deve ter no máximo 5 MB.");
                }

                int n = in.read(buffer, 0, toRead);
                if (n == -1) {
                    break;
                }

                totalRead += n;
                if (totalRead > MAX_BYTES) {
                    throw new RemoteImageFetchException("A imagem deve ter no máximo 5 MB.");
                }
                baos.write(buffer, 0, n);
            }
        }

        return baos.toByteArray();
    }

    private void logHost(String host) {
        if (host == null) {
            return;
        }
        // Sanitize: strip CR, LF and control chars, truncate to 100
        String sanitized = host.replaceAll("[\\r\\n\\p{Cntrl}]", "");
        if (sanitized.length() > 100) {
            sanitized = sanitized.substring(0, 100);
        }
        log.info("Importação de imagem: host={}", sanitized);
    }

    static class GuardedSocketFactory extends SocketFactory {
        private final SocketFactory delegate;
        private final OutboundPolicy policy;

        GuardedSocketFactory(SocketFactory delegate, OutboundPolicy policy) {
            this.delegate = delegate;
            this.policy = policy;
        }

        @Override
        public Socket createSocket() throws IOException {
            return new Socket() {
                @Override
                public void connect(SocketAddress endpoint, int timeout) throws IOException {
                    if (endpoint instanceof InetSocketAddress isa) {
                        if (!policy.isAllowedAddress(isa.getAddress())) {
                            throw new IOException("Address rejected by OutboundPolicy socket guard: " + isa.getAddress());
                        }
                    }
                    super.connect(endpoint, timeout);
                }
            };
        }

        @Override
        public Socket createSocket(String host, int port) throws IOException {
            InetAddress addr = InetAddress.getByName(host);
            if (!policy.isAllowedAddress(addr)) {
                throw new IOException("Address rejected by OutboundPolicy socket guard: " + addr);
            }
            return delegate.createSocket(host, port);
        }

        @Override
        public Socket createSocket(String host, int port, InetAddress localHost, int localPort) throws IOException {
            InetAddress addr = InetAddress.getByName(host);
            if (!policy.isAllowedAddress(addr)) {
                throw new IOException("Address rejected by OutboundPolicy socket guard: " + addr);
            }
            return delegate.createSocket(host, port, localHost, localPort);
        }

        @Override
        public Socket createSocket(InetAddress host, int port) throws IOException {
            if (!policy.isAllowedAddress(host)) {
                throw new IOException("Address rejected by OutboundPolicy socket guard: " + host);
            }
            return delegate.createSocket(host, port);
        }

        @Override
        public Socket createSocket(InetAddress address, int port, InetAddress localAddress, int localPort) throws IOException {
            if (!policy.isAllowedAddress(address)) {
                throw new IOException("Address rejected by OutboundPolicy socket guard: " + address);
            }
            return delegate.createSocket(address, port, localAddress, localPort);
        }
    }
}
