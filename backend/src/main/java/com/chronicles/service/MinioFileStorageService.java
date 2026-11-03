package com.chronicles.service;

import io.minio.*;
import io.minio.messages.Item;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class MinioFileStorageService implements FileStorageService {

    private final MinioClient minioClient;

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

    public void bootstrapBucket() {
        try {
            boolean exists = minioClient.bucketExists(BucketExistsArgs.builder().bucket(bucketName).build());
            if (!exists) {
                minioClient.makeBucket(MakeBucketArgs.builder().bucket(bucketName).build());
                log.info("Bucket '{}' criado com sucesso no MinIO.", bucketName);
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

            minioClient.setBucketPolicy(
                    SetBucketPolicyArgs.builder()
                            .bucket(bucketName)
                            .config(policyJson)
                            .build()
            );
            log.info("Política pública de leitura configurada para o bucket '{}' no MinIO.", bucketName);
        } catch (Exception e) {
            log.error("Erro ao preparar bucket '{}' no MinIO", bucketName, e);
            throw new IllegalStateException("Não foi possível preparar o bucket " + bucketName + " (minio.bootstrap-bucket=true)", e);
        }
    }

    @Override
    public void put(String key, byte[] bytes, String contentType) {
        try {
            minioClient.putObject(
                    PutObjectArgs.builder()
                            .bucket(bucketName)
                            .object(key)
                            .stream(new ByteArrayInputStream(bytes), bytes.length, -1)
                            .contentType(contentType)
                            .headers(Map.of("Cache-Control", "public, max-age=31536000, immutable"))
                            .build()
            );
        } catch (Exception e) {
            log.error("Erro ao salvar arquivo no armazenamento: key={}", key, e);
            throw new RuntimeException("Falha ao salvar arquivo no armazenamento", e);
        }
    }

    @Override
    public void remove(String key) {
        try {
            minioClient.removeObject(
                    RemoveObjectArgs.builder()
                            .bucket(bucketName)
                            .object(key)
                            .build()
            );
        } catch (Exception e) {
            log.error("Erro ao remover arquivo do armazenamento: key={}", key, e);
            throw new RuntimeException("Falha ao remover arquivo do armazenamento", e);
        }
    }

    @Override
    public List<StoredObject> list() {
        try {
            Iterable<Result<Item>> results = minioClient.listObjects(
                    ListObjectsArgs.builder()
                            .bucket(bucketName)
                            .recursive(true)
                            .build()
            );
            List<StoredObject> objects = new ArrayList<>();
            for (Result<Item> result : results) {
                Item item = result.get();
                if (!item.isDir()) {
                    Instant lastModified = item.lastModified() != null
                            ? item.lastModified().toInstant()
                            : Instant.now();
                    objects.add(new StoredObject(item.objectName(), item.size(), lastModified));
                }
            }
            return objects;
        } catch (Exception e) {
            log.error("Falha ao listar o armazenamento no bucket {}", bucketName, e);
            throw new RuntimeException("Falha ao listar o armazenamento", e);
        }
    }
}
