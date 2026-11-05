package com.chronicles.media;

import com.chronicles.media.RemoteImageFetcher.GuardedSocketFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.net.SocketFactory;
import javax.net.ssl.SSLSocketFactory;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketAddress;
import java.net.StandardSocketOptions;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class GuardedSocketFactoryTest {

    private GuardedSocketFactory factory;

    @BeforeEach
    void setUp() {
        factory = new GuardedSocketFactory(SocketFactory.getDefault(), new OutboundPolicy());
    }

    @ParameterizedTest(name = "connect to loopback or RFC1918 address {0} is rejected with IOException")
    @ValueSource(strings = {
            "127.0.0.1",
            "127.0.0.2",
            "10.0.0.1",
            "192.168.1.1",
            "172.16.0.1",
            "::1"
    })
    void connect_blockedAddresses_throwsIOException(String ip) throws Exception {
        try (Socket socket = factory.createSocket()) {
            InetSocketAddress endpoint = new InetSocketAddress(InetAddress.getByName(ip), 80);

            assertThatThrownBy(() -> socket.connect(endpoint, 1000))
                    .isInstanceOf(IOException.class)
                    .hasMessageStartingWith("Address rejected by OutboundPolicy socket guard:");
        }
    }

    @Test
    @DisplayName("connect to unresolved InetSocketAddress throws IOException")
    void connect_unresolvedAddress_throwsIOException() throws Exception {
        try (Socket socket = factory.createSocket()) {
            InetSocketAddress unresolved = InetSocketAddress.createUnresolved("unresolved.example.test", 80);

            assertThatThrownBy(() -> socket.connect(unresolved, 1000))
                    .isInstanceOf(IOException.class)
                    .hasMessageContaining("Address is unresolved: unresolved.example.test");
        }
    }

    @Test
    @DisplayName("connect to non-InetSocketAddress throws IOException (fails closed)")
    void connect_nonInetSocketAddress_throwsIOException() throws Exception {
        try (Socket socket = factory.createSocket()) {
            SocketAddress customEndpoint = new SocketAddress() {};

            assertThatThrownBy(() -> socket.connect(customEndpoint, 1000))
                    .isInstanceOf(IOException.class)
                    .hasMessageStartingWith("Unsupported socket address type:");
        }
    }

    @Test
    @DisplayName("connect with null endpoint throws IOException")
    void connect_nullEndpoint_throwsIOException() throws Exception {
        try (Socket socket = factory.createSocket()) {
            assertThatThrownBy(() -> socket.connect(null, 1000))
                    .isInstanceOf(IOException.class)
                    .hasMessageStartingWith("Unsupported socket address type: null");
        }
    }

    @Test
    @DisplayName("createSocket() uses delegate.createSocket() as base socket and delegates connect on allowed IP")
    void createSocket_usesDelegateSocket_andDelegatesConnectWhenAllowed() throws Exception {
        SocketFactory mockDelegateFactory = mock(SocketFactory.class);
        Socket mockBaseSocket = mock(Socket.class);
        when(mockDelegateFactory.createSocket()).thenReturn(mockBaseSocket);

        GuardedSocketFactory guardedFactory = new GuardedSocketFactory(mockDelegateFactory, new OutboundPolicy());
        try (Socket guardedSocket = guardedFactory.createSocket()) {
            verify(mockDelegateFactory, times(1)).createSocket();

            // 93.184.216.34 is example.com's public IP (allowed by OutboundPolicy)
            InetSocketAddress allowedEndpoint = new InetSocketAddress(InetAddress.getByName("93.184.216.34"), 80);
            guardedSocket.connect(allowedEndpoint, 500);

            verify(mockBaseSocket, times(1)).connect(allowedEndpoint, 500);
        }
    }

    @Test
    @DisplayName("Unused createSocket overloads throw UnsupportedOperationException")
    void unusedCreateSocketOverloads_throwUnsupportedOperationException() throws Exception {
        InetAddress loopback = InetAddress.getByName("127.0.0.1");

        assertThatThrownBy(() -> factory.createSocket("example.com", 80))
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessage("Only createSocket() with connect() is supported");

        assertThatThrownBy(() -> factory.createSocket("example.com", 80, loopback, 0))
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessage("Only createSocket() with connect() is supported");

        assertThatThrownBy(() -> factory.createSocket(loopback, 80))
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessage("Only createSocket() with connect() is supported");

        assertThatThrownBy(() -> factory.createSocket(loopback, 80, loopback, 0))
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessage("Only createSocket() with connect() is supported");
    }

    @Test
    @DisplayName("GuardedSocket forwards socket options, performance preferences and channel to delegate")
    void guardedSocket_forwardsExtendedOptionsToDelegate() throws Exception {
        Socket mockDelegate = mock(Socket.class);
        SocketFactory mockFactory = mock(SocketFactory.class);
        when(mockFactory.createSocket()).thenReturn(mockDelegate);

        GuardedSocketFactory guardedFactory = new GuardedSocketFactory(mockFactory, new OutboundPolicy());
        try (Socket socket = guardedFactory.createSocket()) {
            socket.setPerformancePreferences(1, 2, 3);
            verify(mockDelegate).setPerformancePreferences(1, 2, 3);

            when(mockDelegate.supportedOptions()).thenReturn(Set.of(StandardSocketOptions.SO_KEEPALIVE));
            assertThat(socket.supportedOptions()).contains(StandardSocketOptions.SO_KEEPALIVE);
            verify(mockDelegate).supportedOptions();

            socket.setOption(StandardSocketOptions.SO_KEEPALIVE, true);
            verify(mockDelegate).setOption(StandardSocketOptions.SO_KEEPALIVE, true);

            when(mockDelegate.getOption(StandardSocketOptions.SO_KEEPALIVE)).thenReturn(true);
            assertThat(socket.getOption(StandardSocketOptions.SO_KEEPALIVE)).isTrue();
            verify(mockDelegate).getOption(StandardSocketOptions.SO_KEEPALIVE);

            when(mockDelegate.getChannel()).thenReturn(null);
            assertThat(socket.getChannel()).isNull();
            verify(mockDelegate).getChannel();
        }
    }

    @Test
    @DisplayName("SSLSocketFactory can wrap GuardedSocket without throwing unsupported operations")
    void sslSocketFactory_canLayerOverGuardedSocket() throws Exception {
        Socket mockDelegate = mock(Socket.class);
        when(mockDelegate.isConnected()).thenReturn(true);
        when(mockDelegate.isClosed()).thenReturn(false);
        when(mockDelegate.getInputStream()).thenReturn(new java.io.ByteArrayInputStream(new byte[0]));
        when(mockDelegate.getOutputStream()).thenReturn(new java.io.ByteArrayOutputStream());

        SocketFactory mockFactory = mock(SocketFactory.class);
        when(mockFactory.createSocket()).thenReturn(mockDelegate);

        GuardedSocketFactory guardedFactory = new GuardedSocketFactory(mockFactory, new OutboundPolicy());
        try (Socket guardedSocket = guardedFactory.createSocket()) {
            SSLSocketFactory sslFactory = (SSLSocketFactory) SSLSocketFactory.getDefault();
            try (Socket sslSocket = sslFactory.createSocket(guardedSocket, "example.com", 443, true)) {
                assertThat(sslSocket).isNotNull();
            }
        }
    }
}
