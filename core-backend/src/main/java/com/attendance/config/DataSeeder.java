package com.attendance.config;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.UserRole;
import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.repository.BranchRepository;

import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class DataSeeder implements CommandLineRunner {

    private static final Logger logger = LoggerFactory.getLogger(DataSeeder.class);

    private final UserRepository userRepository;
    private final com.attendance.module.auth.repository.BranchRepository branchRepository;
    private final PasswordEncoder passwordEncoder;
    private final boolean seedAdminEnabled;
    private final String seedAdminEmail;
    private final String seedAdminPassword;

    public DataSeeder(
            UserRepository userRepository,
            com.attendance.module.auth.repository.BranchRepository branchRepository,
            PasswordEncoder passwordEncoder,
            @Value("${attendance.seed-admin.enabled:true}") boolean seedAdminEnabled,
            @Value("${attendance.seed-admin.email:admin@congty.com}") String seedAdminEmail,
            @Value("${attendance.seed-admin.password:}") String seedAdminPassword) {
        this.userRepository = userRepository;
        this.branchRepository = branchRepository;
        this.passwordEncoder = passwordEncoder;
        this.seedAdminEnabled = seedAdminEnabled;
        this.seedAdminEmail = seedAdminEmail;
        this.seedAdminPassword = seedAdminPassword;
    }

    @Override
    public void run(String... args) {
        // Seed Trụ sở chính mặc định nếu chưa có
        com.attendance.module.auth.model.Branch hq = null;
        if (branchRepository.count() == 0) {
            hq = branchRepository.save(com.attendance.module.auth.model.Branch.builder()
                    .branchCode("HN-HQ")
                    .branchName("Trụ sở Chính - Hà Nội")
                    .address("Tòa nhà Công nghệ, Cầu Giấy, Hà Nội")
                    .latitude(21.01839651)
                    .longitude(105.80957066)
                    .radiusMeters(100.0)
                    .accuracyToleranceMeters(50.0)
                    .maxAllowedAccuracy(150.0)
                    .allowedIpRanges("192.168.1.0/24, 14.241.23.102")
                    .verificationMode("GPS_OR_IP")
                    .isHeadquarters(true)
                    .status(com.attendance.enums.AccountStatus.ACTIVE)
                    .build());
            logger.info("Default headquarters branch HN-HQ created.");
        } else {
            hq = branchRepository.findByIsHeadquartersTrue().orElse(null);
        }

        if (!seedAdminEnabled || userRepository.count() > 0) {
            return;
        }

        if (seedAdminPassword == null || seedAdminPassword.isBlank()) {
            logger.warn("Users table is empty but SEED_ADMIN_PASSWORD is not configured. Skipping default admin seed.");
            return;
        }

        User admin = User.builder()
                .fullName("Quan Tri Vien (He Thong)")
                .email(seedAdminEmail)
                .password(passwordEncoder.encode(seedAdminPassword))
                .role(com.attendance.enums.UserRole.ADMIN.value())
                .status(com.attendance.enums.AccountStatus.ACTIVE)
                .mustChangePassword(true)
                .branch(hq)
                .build();

        userRepository.save(admin);
        logger.info("Default admin account was created with email {}. Change its password after first login.",
                seedAdminEmail);
    }
}
