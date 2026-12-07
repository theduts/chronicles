package com.chronicles.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;

import java.net.URI;

/**
 * Cliente S3 do armazenamento de mídias. Funciona com o MinIO local (http://localhost:9000) e com o
 * Supabase Storage (https://&lt;ref&gt;.supabase.co/storage/v1/s3): o endpoint pode ter caminho, que o
 * SDK preserva. As propriedades mantêm o prefixo "minio." para não quebrar .env e deploys existentes.
 */
@Configuration
public class S3Config {

    /** Região usada quando nenhuma é configurada (o MinIO aceita qualquer uma). */
    static final String DEFAULT_REGION = "us-east-1";

    @Bean(destroyMethod = "close")
    public S3Client s3Client(@Value("${minio.url}") String url,
                             @Value("${minio.access-key}") String accessKey,
                             @Value("${minio.secret-key}") String secretKey,
                             @Value("${minio.region:}") String region) {
        return S3Client.builder()
                .endpointOverride(URI.create(url))
                .region(Region.of(region == null || region.isBlank() ? DEFAULT_REGION : region.trim()))
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(accessKey, secretKey)))
                .httpClientBuilder(UrlConnectionHttpClient.builder())
                // Endereço no formato <endpoint>/<bucket>/<chave>: o Supabase e o MinIO não usam o bucket como subdomínio
                .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
                // Checksums só quando a operação exige: os CRC automáticos do SDK não são aceitos por todo provedor compatível com S3
                .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
                .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
                .build();
    }
}
