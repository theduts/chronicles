package com.chronicles.service;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.S3Object;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Armazenamento de mídias em qualquer serviço compatível com S3 (Supabase Storage em produção, MinIO local).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class S3FileStorageService implements FileStorageService {

    private static final String CACHE_CONTROL = "public, max-age=31536000, immutable";

    private final S3Client s3Client;

    @Value("${minio.bucket-name}")
    private String bucketName;

    @Value("${minio.bootstrap-bucket:false}")
    private boolean bootstrapBucketEnabled;

    @PostConstruct
    public void init() {
        if (bootstrapBucketEnabled) {
            bootstrapBucket();
        }
    }

    /**
     * Só para desenvolvimento local (MinIO): cria o bucket e libera leitura anônima dos objetos.
     * Em produção o bucket é provisionado pelo administrador (minio.bootstrap-bucket=false).
     */
    public void bootstrapBucket() {
        try {
            if (!bucketExists()) {
                s3Client.createBucket(b -> b.bucket(bucketName));
                log.info("Bucket '{}' criado com sucesso.", bucketName);
            }

            String policyJson = String.format("""
                {
                  "Version": "2012-10-17",
                  "Statement": [
                    {
                      "Effect": "Allow",
                      "Principal": "*",
                      "Action": ["s3:GetObject"],
                      "Resource": ["arn:aws:s3:::%s/*"]
                    }
                  ]
                }
                """, bucketName);

            s3Client.putBucketPolicy(b -> b.bucket(bucketName).policy(policyJson));
            log.info("Política pública de leitura configurada para o bucket '{}'.", bucketName);
        } catch (Exception e) {
            log.error("Erro ao preparar bucket '{}'", bucketName, e);
            throw new IllegalStateException("Não foi possível preparar o bucket " + bucketName + " (minio.bootstrap-bucket=true)", e);
        }
    }

    private boolean bucketExists() {
        try {
            s3Client.headBucket(b -> b.bucket(bucketName));
            return true;
        } catch (NoSuchBucketException e) {
            return false;
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                return false;
            }
            throw e;
        }
    }

    @Override
    public void put(String key, byte[] bytes, String contentType) {
        try {
            s3Client.putObject(
                    b -> b.bucket(bucketName)
                            .key(key)
                            .contentType(contentType)
                            .contentLength((long) bytes.length)
                            .cacheControl(CACHE_CONTROL),
                    RequestBody.fromBytes(bytes)
            );
        } catch (Exception e) {
            log.error("Erro ao salvar arquivo no armazenamento: key={}", key, e);
            throw new RuntimeException("Falha ao salvar arquivo no armazenamento", e);
        }
    }

    @Override
    public void remove(String key) {
        try {
            s3Client.deleteObject(b -> b.bucket(bucketName).key(key));
        } catch (Exception e) {
            log.error("Erro ao remover arquivo do armazenamento: key={}", key, e);
            throw new RuntimeException("Falha ao remover arquivo do armazenamento", e);
        }
    }

    @Override
    public List<StoredObject> list() {
        try {
            List<StoredObject> objects = new ArrayList<>();
            ListObjectsV2Request request = ListObjectsV2Request.builder().bucket(bucketName).build();
            for (S3Object object : s3Client.listObjectsV2Paginator(request).contents()) {
                if (object.key().endsWith("/")) {
                    continue; // marcador de "pasta", não é arquivo
                }
                Instant lastModified = object.lastModified() != null ? object.lastModified() : Instant.now();
                long size = object.size() != null ? object.size() : 0L;
                objects.add(new StoredObject(object.key(), size, lastModified));
            }
            return objects;
        } catch (Exception e) {
            log.error("Falha ao listar o armazenamento no bucket {}", bucketName, e);
            throw new RuntimeException("Falha ao listar o armazenamento", e);
        }
    }
}
