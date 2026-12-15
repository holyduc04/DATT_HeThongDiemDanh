package com.attendance.config;

import com.cloudinary.Cloudinary;
import com.cloudinary.utils.ObjectUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class CloudinaryConfig {

    @Value("${cloudinary.url:}")
    private String cloudinaryUrl;

    @Bean
    public Cloudinary cloudinary() {
        if (cloudinaryUrl == null || !cloudinaryUrl.trim().startsWith("cloudinary://")) {
            return new Cloudinary(ObjectUtils.asMap("cloud_name", "disabled"));
        }
        return new Cloudinary(cloudinaryUrl.trim());
    }
}
