package com.attendance.config;

import io.minio.BucketExistsArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.SetBucketPolicyArgs;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@Slf4j
public class MinioConfig {

    @Value("${minio.endpoint:http://localhost:9000}")
    private String endpoint;

    @Value("${minio.external-endpoint:http://localhost:9000}")
    private String externalEndpoint;

    @Value("${minio.access-key:minioadmin}")
    private String accessKey;

    @Value("${minio.secret-key:minioadmin}")
    private String secretKey;

    @Value("${minio.bucket-name:attendance}")
    private String bucketName;

    @Bean("minioPresignClient")
    public MinioClient minioPresignClient() {
        String signEndpoint = (externalEndpoint != null && !externalEndpoint.isBlank()) ? externalEndpoint : endpoint;
        return MinioClient.builder()
                .endpoint(signEndpoint)
                .region("us-east-1")
                .credentials(accessKey, secretKey)
                .build();
    }

    @Bean
    @org.springframework.context.annotation.Primary
    public MinioClient minioClient() {
        MinioClient client = MinioClient.builder()
                .endpoint(endpoint)
                .credentials(accessKey, secretKey)
                .build();

        try {
            boolean found = client.bucketExists(BucketExistsArgs.builder().bucket(bucketName).build());
            if (!found) {
                log.info("MinIO bucket '{}' not found. Creating bucket...", bucketName);
                client.makeBucket(MakeBucketArgs.builder().bucket(bucketName).build());

                // Public read policy for bucket so browsers can view images directly
                String policy = "{\n" +
                        "  \"Version\": \"2012-10-17\",\n" +
                        "  \"Statement\": [\n" +
                        "    {\n" +
                        "      \"Effect\": \"Allow\",\n" +
                        "      \"Principal\": {\"AWS\": [\"*\"]},\n" +
                        "      \"Action\": [\"s3:GetBucketLocation\", \"s3:ListBucket\"],\n" +
                        "      \"Resource\": [\"arn:aws:s3:::" + bucketName + "\"]\n" +
                        "    },\n" +
                        "    {\n" +
                        "      \"Effect\": \"Allow\",\n" +
                        "      \"Principal\": {\"AWS\": [\"*\"]},\n" +
                        "      \"Action\": [\"s3:GetObject\"],\n" +
                        "      \"Resource\": [\"arn:aws:s3:::" + bucketName + "/*\"]\n" +
                        "    }\n" +
                        "  ]\n" +
                        "}";
                client.setBucketPolicy(SetBucketPolicyArgs.builder().bucket(bucketName).config(policy).build());
                log.info("MinIO bucket '{}' initialized with public read policy.", bucketName);
            } else {
                log.info("MinIO bucket '{}' already exists and is ready.", bucketName);
            }
        } catch (Exception e) {
            log.warn("MinIO bucket initialization deferred (server may be offline): {}", e.getMessage());
        }

        return client;
    }
}
