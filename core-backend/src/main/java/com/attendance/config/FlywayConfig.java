package com.attendance.config;

import org.springframework.boot.autoconfigure.flyway.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Cấu hình chiến lược migration Flyway.
 * Tự động chạy repair() trước khi migrate() để cập nhật checksum nếu file migration được điều chỉnh trong quá trình phát triển,
 * tránh lỗi 'Migration checksum mismatch' làm gián đoạn hệ thống.
 */
@Configuration
public class FlywayConfig {

    @Bean
    public FlywayMigrationStrategy flywayMigrationStrategy() {
        return flyway -> {
            flyway.repair();
            flyway.migrate();
        };
    }
}
