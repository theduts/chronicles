package com.chronicles.media;

import lombok.extern.slf4j.Slf4j;
import okhttp3.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.Socket;
import java.net.SocketAddress;
import java.net.SocketException;
import java.net.SocketOption;
import java.nio.channels.SocketChannel;
import java.time.Duration;
import java.util.Set;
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
            Socket base = delegate.createSocket();
            return new GuardedSocket(base, policy);
        }

        @Override
        public Socket createSocket(String host, int port) throws IOException {
            throw new UnsupportedOperationException("Only createSocket() with connect() is supported");
        }

        @Override
        public Socket createSocket(String host, int port, InetAddress localHost, int localPort) throws IOException {
            throw new UnsupportedOperationException("Only createSocket() with connect() is supported");
        }

        @Override
        public Socket createSocket(InetAddress host, int port) throws IOException {
            throw new UnsupportedOperationException("Only createSocket() with connect() is supported");
        }

        @Override
        public Socket createSocket(InetAddress address, int port, InetAddress localAddress, int localPort) throws IOException {
            throw new UnsupportedOperationException("Only createSocket() with connect() is supported");
        }
    }

    static class GuardedSocket extends Socket {
        private final Socket delegate;
        private final OutboundPolicy policy;

        GuardedSocket(Socket delegate, OutboundPolicy policy) {
            this.delegate = delegate;
            this.policy = policy;
        }

        @Override
        public void connect(SocketAddress endpoint) throws IOException {
            connect(endpoint, 0);
        }

        @Override
        public void connect(SocketAddress endpoint, int timeout) throws IOException {
            if (!(endpoint instanceof InetSocketAddress isa)) {
                throw new IOException("Unsupported socket address type: " + (endpoint == null ? "null" : endpoint.getClass().getName()));
            }
            if (isa.isUnresolved()) {
                throw new IOException("Address is unresolved: " + isa.getHostString());
            }
            if (!policy.isAllowedAddress(isa.getAddress())) {
                throw new IOException("Address rejected by OutboundPolicy socket guard: " + isa.getAddress());
            }
            delegate.connect(endpoint, timeout);
        }

        @Override
        public void bind(SocketAddress bindpoint) throws IOException {
            delegate.bind(bindpoint);
        }

        @Override
        public InetAddress getInetAddress() {
            return delegate.getInetAddress();
        }

        @Override
        public InetAddress getLocalAddress() {
            return delegate.getLocalAddress();
        }

        @Override
        public int getPort() {
            return delegate.getPort();
        }

        @Override
        public int getLocalPort() {
            return delegate.getLocalPort();
        }

        @Override
        public SocketAddress getRemoteSocketAddress() {
            return delegate.getRemoteSocketAddress();
        }

        @Override
        public SocketAddress getLocalSocketAddress() {
            return delegate.getLocalSocketAddress();
        }

        @Override
        public InputStream getInputStream() throws IOException {
            return delegate.getInputStream();
        }

        @Override
        public OutputStream getOutputStream() throws IOException {
            return delegate.getOutputStream();
        }

        @Override
        public void setTcpNoDelay(boolean on) throws SocketException {
            delegate.setTcpNoDelay(on);
        }

        @Override
        public boolean getTcpNoDelay() throws SocketException {
            return delegate.getTcpNoDelay();
        }

        @Override
        public void setSoLinger(boolean on, int linger) throws SocketException {
            delegate.setSoLinger(on, linger);
        }

        @Override
        public int getSoLinger() throws SocketException {
            return delegate.getSoLinger();
        }

        @Override
        public void sendUrgentData(int data) throws IOException {
            delegate.sendUrgentData(data);
        }

        @Override
        public void setOOBInline(boolean on) throws SocketException {
            delegate.setOOBInline(on);
        }

        @Override
        public boolean getOOBInline() throws SocketException {
            return delegate.getOOBInline();
        }

        @Override
        public synchronized void setSoTimeout(int timeout) throws SocketException {
            delegate.setSoTimeout(timeout);
        }

        @Override
        public synchronized int getSoTimeout() throws SocketException {
            return delegate.getSoTimeout();
        }

        @Override
        public synchronized void setSendBufferSize(int size) throws SocketException {
            delegate.setSendBufferSize(size);
        }

        @Override
        public synchronized int getSendBufferSize() throws SocketException {
            return delegate.getSendBufferSize();
        }

        @Override
        public synchronized void setReceiveBufferSize(int size) throws SocketException {
            delegate.setReceiveBufferSize(size);
        }

        @Override
        public synchronized int getReceiveBufferSize() throws SocketException {
            return delegate.getReceiveBufferSize();
        }

        @Override
        public void setKeepAlive(boolean on) throws SocketException {
            delegate.setKeepAlive(on);
        }

        @Override
        public boolean getKeepAlive() throws SocketException {
            return delegate.getKeepAlive();
        }

        @Override
        public void setTrafficClass(int tc) throws SocketException {
            delegate.setTrafficClass(tc);
        }

        @Override
        public int getTrafficClass() throws SocketException {
            return delegate.getTrafficClass();
        }

        @Override
        public void setReuseAddress(boolean on) throws SocketException {
            delegate.setReuseAddress(on);
        }

        @Override
        public boolean getReuseAddress() throws SocketException {
            return delegate.getReuseAddress();
        }

        @Override
        public synchronized void close() throws IOException {
            delegate.close();
        }

        @Override
        public void shutdownInput() throws IOException {
            delegate.shutdownInput();
        }

        @Override
        public void shutdownOutput() throws IOException {
            delegate.shutdownOutput();
        }

        @Override
        public String toString() {
            return delegate.toString();
        }

        @Override
        public boolean isConnected() {
            return delegate.isConnected();
        }

        @Override
        public boolean isBound() {
            return delegate.isBound();
        }

        @Override
        public boolean isClosed() {
            return delegate.isClosed();
        }

        @Override
        public boolean isInputShutdown() {
            return delegate.isInputShutdown();
        }

        @Override
        public boolean isOutputShutdown() {
            return delegate.isOutputShutdown();
        }

        @Override
        public <T> Socket setOption(SocketOption<T> name, T value) throws IOException {
            delegate.setOption(name, value);
            return this;
        }

        @Override
        public <T> T getOption(SocketOption<T> name) throws IOException {
            return delegate.getOption(name);
        }

        @Override
        public Set<SocketOption<?>> supportedOptions() {
            return delegate.supportedOptions();
        }

        @Override
        public void setPerformancePreferences(int connectionTime, int latency, int bandwidth) {
            delegate.setPerformancePreferences(connectionTime, latency, bandwidth);
        }

        @Override
        public SocketChannel getChannel() {
            return delegate.getChannel();
        }
    }
}
