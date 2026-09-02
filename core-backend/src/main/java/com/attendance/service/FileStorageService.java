package com.attendance.service;

import com.cloudinary.Cloudinary;
import com.cloudinary.utils.ObjectUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import org.springframework.web.multipart.MultipartFile;
import java.util.Base64;
import java.util.Map;

@Service
public class FileStorageService {

    @Autowired
    private Cloudinary cloudinary;

    public String saveSnapshot(String imageBase64, String filePrefix, Long userId) {
        if (imageBase64 == null || imageBase64.isEmpty()) {
            return null;
        }

        try {
            String[] parts = imageBase64.split(",");
            String imageString = parts.length > 1 ? parts[1] : parts[0];
            byte[] imageBytes = Base64.getDecoder().decode(imageString);

            String fileName = filePrefix + "_" + userId + "_" + System.currentTimeMillis();
            
            String subFolder = "snapshots";
            if ("avatar".equals(filePrefix)) {
                subFolder = "employees";
            }

            // Upload to Cloudinary
            @SuppressWarnings("unchecked")
            Map<String, Object> uploadResult = cloudinary.uploader().upload(imageBytes, ObjectUtils.asMap(
                "folder", "attendance-system/" + subFolder,
                "public_id", fileName
            ));

            return uploadResult.get("secure_url").toString();
        } catch (Exception e) {
            System.out.println("Lỗi khi tải ảnh lên Cloudinary: " + e.getMessage());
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

            @SuppressWarnings("unchecked")
            Map<String, Object> uploadResult = cloudinary.uploader().upload(file.getBytes(), ObjectUtils.asMap(
                "folder", "attendance-system/" + subFolder,
                "public_id", fileName,
                "resource_type", "auto" // Hỗ trợ cả PDF, Image, Raw...
            ));

            return uploadResult.get("secure_url").toString();
        } catch (Exception e) {
            System.out.println("Lỗi khi tải file lên Cloudinary: " + e.getMessage());
            return null;
        }
    }

    public void deleteFile(String url) {
        if (url == null || url.isEmpty() || !url.contains("attendance-system/")) {
            return;
        }
        try {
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
        } catch (Exception e) {
            System.out.println("Lỗi khi xóa file trên Cloudinary: " + e.getMessage());
        }
    }
}
