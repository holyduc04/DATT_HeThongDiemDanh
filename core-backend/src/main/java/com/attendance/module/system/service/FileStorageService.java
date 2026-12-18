package com.attendance.module.system.service;

import com.cloudinary.Cloudinary;
import com.cloudinary.utils.ObjectUtils;
import io.minio.BucketExistsArgs;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.StatObjectArgs;
import io.minio.http.Method;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
@Slf4j
public class FileStorageService {

    @Autowired(required = false)
    private Cloudinary cloudinary;

    @Autowired(required = false)
    private MinioClient minioClient;

    @Autowired(required = false)
    @Qualifier("minioPresignClient")
    private MinioClient minioPresignClient;

    @Value("${storage.type:minio}")
    private String storageType;

    @Value("${minio.external-endpoint:http://localhost:9000}")
    private String minioExternalEndpoint;

    @Value("${minio.bucket-name:attendance}")
    private String minioBucketName;

    public String saveSnapshot(String imageBase64, String filePrefix, Long userId) {
        if (imageBase64 == null || imageBase64.isEmpty()) {
            return null;
        }

        try {
            String[] parts = imageBase64.split(",", 2);
            String imageString = parts.length > 1 ? parts[1] : parts[0];
            byte[] imageBytes = Base64.getMimeDecoder().decode(imageString.trim());

            String fileName = filePrefix + "_" + userId + "_" + System.currentTimeMillis() + ".jpg";
            String subFolder = "avatar".equals(filePrefix) ? "avatars" : "snapshots";

            // Ưu tiên MinIO Self-Hosted Object Storage
            if ("minio".equalsIgnoreCase(storageType) && minioClient != null) {
                ensureMinioBucketExists();
                String objectPath = subFolder + "/" + fileName;
                try (InputStream stream = new ByteArrayInputStream(imageBytes)) {
                    minioClient.putObject(
                            PutObjectArgs.builder()
                                    .bucket(minioBucketName)
                                    .object(objectPath)
                                    .stream(stream, imageBytes.length, -1)
                                    .contentType("image/jpeg")
                                    .build()
                    );
                }
                String fileUrl = trimTrailingSlash(minioExternalEndpoint) + "/" + minioBucketName + "/" + objectPath;
                log.info("Uploaded snapshot to MinIO: {}", fileUrl);
                return fileUrl;
            }

            // Fallback sang Cloudinary nếu cấu hình storageType = cloudinary
            if (cloudinary != null) {
                String publicId = filePrefix + "_" + userId + "_" + System.currentTimeMillis();
                @SuppressWarnings("unchecked")
                Map<String, Object> uploadResult = cloudinary.uploader().upload(imageBytes, ObjectUtils.asMap(
                        "folder", "attendance-system/" + subFolder,
                        "public_id", publicId
                ));
                return uploadResult.get("secure_url").toString();
            }

            log.warn("No storage provider available to save snapshot.");
            return null;
        } catch (Exception e) {
            log.error("Lỗi khi lưu ảnh snapshot: {}", e.getMessage(), e);
            return null;
        }
    }

    public String uploadFile(MultipartFile file, String filePrefix, Long userId) {
        if (file == null || file.isEmpty()) {
            return null;
        }

        try {
            String originalFilename = file.getOriginalFilename();
            String extension = "";
            if (originalFilename != null && originalFilename.contains(".")) {
                extension = originalFilename.substring(originalFilename.lastIndexOf("."));
            }

            String fileName = filePrefix + "_" + userId + "_" + System.currentTimeMillis() + extension;
            String subFolder = "documents";

            // Ưu tiên MinIO
            if ("minio".equalsIgnoreCase(storageType) && minioClient != null) {
                ensureMinioBucketExists();
                String objectPath = subFolder + "/" + fileName;
                String contentType = file.getContentType() != null ? file.getContentType() : "application/octet-stream";
                try (InputStream stream = file.getInputStream()) {
                    minioClient.putObject(
                            PutObjectArgs.builder()
                                    .bucket(minioBucketName)
                                    .object(objectPath)
                                    .stream(stream, file.getSize(), -1)
                                    .contentType(contentType)
                                    .build()
                    );
                }
                String fileUrl = trimTrailingSlash(minioExternalEndpoint) + "/" + minioBucketName + "/" + objectPath;
                log.info("Uploaded document to MinIO: {}", fileUrl);
                return fileUrl;
            }

            // Fallback Cloudinary
            if (cloudinary != null) {
                @SuppressWarnings("unchecked")
                Map<String, Object> uploadResult = cloudinary.uploader().upload(file.getBytes(), ObjectUtils.asMap(
                        "folder", "attendance-system/" + subFolder,
                        "public_id", filePrefix + "_" + userId + "_" + System.currentTimeMillis(),
                        "resource_type", "auto"
                ));
                return uploadResult.get("secure_url").toString();
            }

            return null;
        } catch (Exception e) {
            log.error("Lỗi khi tải file: {}", e.getMessage(), e);
            return null;
        }
    }

    public void deleteFile(String url) {
        if (url == null || url.isEmpty()) {
            return;
        }
        try {
            // Xóa file trên MinIO
            if (url.contains("/" + minioBucketName + "/") && minioClient != null) {
                int bucketIdx = url.indexOf("/" + minioBucketName + "/");
                String objectPath = url.substring(bucketIdx + minioBucketName.length() + 2);
                minioClient.removeObject(
                        RemoveObjectArgs.builder()
                                .bucket(minioBucketName)
                                .object(objectPath)
                                .build()
                );
                log.info("Deleted object from MinIO: {}", objectPath);
                return;
            }

            // Xóa file trên Cloudinary
            if (cloudinary != null && url.contains("attendance-system/")) {
                int startIndex = url.indexOf("attendance-system/");
                int endIndex = url.lastIndexOf(".");

                String resourceType = "image";
                if (url.contains("/raw/upload/")) {
                    resourceType = "raw";
                } else if (url.contains("/video/upload/")) {
                    resourceType = "video";
                }

                if (endIndex == -1 || endIndex < startIndex || "raw".equals(resourceType)) {
                    endIndex = url.length();
                }

                String publicId = url.substring(startIndex, endIndex);
                cloudinary.uploader().destroy(publicId, ObjectUtils.asMap("resource_type", resourceType));
                log.info("Deleted object from Cloudinary: {}", publicId);
            }
        } catch (Exception e) {
            log.error("Lỗi khi xóa file: {}", e.getMessage(), e);
        }
    }

    public String saveVerificationFrame(String jobUuid, int frameIndex, String imageBase64) {
        if (imageBase64 == null || imageBase64.isEmpty() || jobUuid == null || jobUuid.isBlank()) {
            return null;
        }
        try {
            int commaIdx = imageBase64.indexOf(',');
            String imageString = commaIdx >= 0 ? imageBase64.substring(commaIdx + 1) : imageBase64;
            byte[] imageBytes = Base64.getDecoder().decode(imageString);
            return saveVerificationFrameBytes(jobUuid, frameIndex, imageBytes);
        } catch (Exception e) {
            log.error("Failed to decode verification frame {}/f{}: {}", jobUuid, frameIndex, e.getMessage(), e);
            return null;
        }
    }

    public String saveVerificationFrameBytes(String jobUuid, int frameIndex, byte[] imageBytes) {
        if (imageBytes == null || imageBytes.length == 0 || jobUuid == null || jobUuid.isBlank()) {
            return null;
        }
        String objectPath = "verification-jobs/" + jobUuid + "/f" + frameIndex + ".jpg";
        try {
            if ("minio".equalsIgnoreCase(storageType) && minioClient != null) {
                try (InputStream stream = new ByteArrayInputStream(imageBytes)) {
                    minioClient.putObject(
                            PutObjectArgs.builder()
                                    .bucket(minioBucketName)
                                    .object(objectPath)
                                    .stream(stream, imageBytes.length, -1)
                                    .contentType("image/jpeg")
                                    .build()
                    );
                }
                return objectPath;
            }
            if (cloudinary != null) {
                @SuppressWarnings("unchecked")
                Map<String, Object> uploadResult = cloudinary.uploader().upload(imageBytes, ObjectUtils.asMap(
                        "folder", "attendance-system/verification-jobs/" + jobUuid,
                        "public_id", "f" + frameIndex
                ));
                return uploadResult.get("secure_url").toString();
            }
            return objectPath;
        } catch (Exception e) {
            log.error("Failed to store verification frame {}: {}", objectPath, e.getMessage(), e);
            return null;
        }
    }

    public List<Map<String, String>> generatePresignedUploadUrls(Long userId, String jobUuid, int frameCount, int expirySeconds) {
        MinioClient signer = minioPresignClient != null ? minioPresignClient : minioClient;
        if (signer == null || userId == null || jobUuid == null || jobUuid.isBlank()) {
            throw new IllegalStateException("MinIO presign client is not available");
        }
        int safeCount = Math.max(1, Math.min(3, frameCount));
        int safeExpiry = Math.max(30, Math.min(300, expirySeconds));
        List<Map<String, String>> uploads = new ArrayList<>(safeCount);
        try {
            for (int i = 0; i < safeCount; i++) {
                String objectKey = "verification-jobs/user-" + userId + "/" + jobUuid + "/f" + i + ".jpg";
                String uploadUrl = signer.getPresignedObjectUrl(
                        GetPresignedObjectUrlArgs.builder()
                                .method(Method.PUT)
                                .bucket(minioBucketName)
                                .object(objectKey)
                                .expiry(safeExpiry, TimeUnit.SECONDS)
                                .build()
                );
                Map<String, String> item = new LinkedHashMap<>();
                item.put("objectKey", objectKey);
                item.put("uploadUrl", uploadUrl);
                uploads.add(item);
            }
            return uploads;
        } catch (Exception e) {
            log.error("Failed to generate MinIO presigned URLs for job {}: {}", jobUuid, e.getMessage(), e);
            throw new RuntimeException("Không thể tạo đường dẫn tải ảnh tạm lên MinIO.", e);
        }
    }

    public boolean objectExists(String objectKey) {
        if (minioClient == null || objectKey == null || objectKey.isBlank()) {
            return false;
        }
        try {
            minioClient.statObject(
                    StatObjectArgs.builder()
                            .bucket(minioBucketName)
                            .object(objectKey)
                            .build()
            );
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public String buildObjectUrl(String objectKeyOrUrl) {
        if (objectKeyOrUrl == null || objectKeyOrUrl.isBlank()) {
            return null;
        }
        if (objectKeyOrUrl.startsWith("http://") || objectKeyOrUrl.startsWith("https://")) {
            return objectKeyOrUrl;
        }
        return trimTrailingSlash(minioExternalEndpoint) + "/" + minioBucketName + "/" + objectKeyOrUrl;
    }

    public void deleteObjectByKey(String objectKeyOrUrl) {
        if (objectKeyOrUrl == null || objectKeyOrUrl.isBlank()) {
            return;
        }
        if (objectKeyOrUrl.startsWith("http://") || objectKeyOrUrl.startsWith("https://")) {
            deleteFile(objectKeyOrUrl);
            return;
        }
        try {
            if (minioClient != null) {
                minioClient.removeObject(
                        RemoveObjectArgs.builder()
                                .bucket(minioBucketName)
                                .object(objectKeyOrUrl)
                                .build()
                );
            }
        } catch (Exception e) {
            log.warn("Failed to remove verification frame {}: {}", objectKeyOrUrl, e.getMessage());
        }
    }

    private void ensureMinioBucketExists() throws Exception {
        boolean exists = minioClient.bucketExists(
                BucketExistsArgs.builder().bucket(minioBucketName).build());
        if (!exists) {
            minioClient.makeBucket(
                    MakeBucketArgs.builder().bucket(minioBucketName).build());
            log.info("Created missing MinIO bucket: {}", minioBucketName);
        }
    }

    private String trimTrailingSlash(String value) {
        if (value == null || value.isBlank()) {
            return "http://localhost:9000";
        }
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }
}
