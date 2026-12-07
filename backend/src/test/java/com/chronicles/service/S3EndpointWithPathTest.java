package com.chronicles.service;

import com.chronicles.config.S3Config;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import software.amazon.awssdk.services.s3.S3Client;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * O Supabase Storage expõe o S3 num endpoint com caminho (https://&lt;ref&gt;.supabase.co/storage/v1/s3).
 * O cliente antigo (MinIO Java) recusava esse endereço ("no path allowed in endpoint"). Aqui um servidor
 * HTTP local imita esse endpoint e confere que as requisições chegam em /storage/v1/s3/&lt;bucket&gt;/&lt;chave&gt;.
 */
class S3EndpointWithPathTest {

    private static final String PREFIX = "/storage/v1/s3";
    private static final String BUCKET = "chronicles";

    private HttpServer server;
    private S3Client s3Client;
    private S3FileStorageService storage;
    private final List<String> requests = new CopyOnWriteArrayList<>();
    private final List<String> putCacheControl = new CopyOnWriteArrayList<>();
    private final List<String> putContentType = new CopyOnWriteArrayList<>();

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::handle);
        server.start();

        String endpoint = "http://127.0.0.1:" + server.getAddress().getPort() + PREFIX;
        s3Client = new S3Config().s3Client(endpoint, "access", "secret", "us-east-2");
        storage = new S3FileStorageService(s3Client);
        ReflectionTestUtils.setField(storage, "bucketName", BUCKET);
    }

    @AfterEach
    void tearDown() {
        s3Client.close();
        server.stop(0);
    }

    private void handle(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        requests.add(method + " " + exchange.getRequestURI().getPath());
        exchange.getRequestBody().readAllBytes();

        byte[] body = new byte[0];
        int status = 200;
        switch (method) {
            case "PUT" -> {
                putCacheControl.add(exchange.getRequestHeaders().getFirst("Cache-Control"));
                putContentType.add(exchange.getRequestHeaders().getFirst("Content-Type"));
            }
            case "DELETE" -> status = 204;
            case "GET" -> {
                body = """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <ListBucketResult xmlns="http://s3.amazonaws.com/doc/2006-03-01/">
                          <Name>chronicles</Name><KeyCount>2</KeyCount><MaxKeys>1000</MaxKeys><IsTruncated>false</IsTruncated>
                          <Contents><Key>media/a.png</Key><LastModified>2026-01-02T03:04:05.000Z</LastModified><Size>123</Size></Contents>
                          <Contents><Key>media/</Key><LastModified>2026-01-02T03:04:05.000Z</LastModified><Size>0</Size></Contents>
                        </ListBucketResult>
                        """.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/xml");
            }
            default -> status = 405;
        }
        exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
        if (body.length > 0) {
            exchange.getResponseBody().write(body);
        }
        exchange.close();
    }

    @Test
    @DisplayName("put envia para <endpoint com caminho>/<bucket>/<chave> com Content-Type e Cache-Control")
    void put_usesPathPrefixAndHeaders() {
        storage.put("media/abc.png", new byte[]{1, 2, 3}, "image/png");

        assertThat(requests).containsExactly("PUT " + PREFIX + "/" + BUCKET + "/media/abc.png");
        assertThat(putContentType).containsExactly("image/png");
        assertThat(putCacheControl).containsExactly("public, max-age=31536000, immutable");
    }

    @Test
    @DisplayName("remove envia DELETE para <endpoint com caminho>/<bucket>/<chave>")
    void remove_usesPathPrefix() {
        storage.remove("media/abc.png");

        assertThat(requests).containsExactly("DELETE " + PREFIX + "/" + BUCKET + "/media/abc.png");
    }

    @Test
    @DisplayName("list consulta <endpoint com caminho>/<bucket> e ignora marcadores de pasta")
    void list_usesPathPrefixAndSkipsFolders() {
        List<StoredObject> objects = storage.list();

        assertThat(requests).containsExactly("GET " + PREFIX + "/" + BUCKET);
        assertThat(objects).extracting(StoredObject::key).containsExactly("media/a.png");
        assertThat(objects.get(0).size()).isEqualTo(123L);
    }
}
