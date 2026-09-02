package com.attendance.config;

import com.attendance.model.User;
import com.attendance.repository.UserRepository;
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
    private final PasswordEncoder passwordEncoder;
    private final boolean seedAdminEnabled;
    private final String seedAdminEmail;
    private final String seedAdminPassword;

    public DataSeeder(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            @Value("${attendance.seed-admin.enabled:true}") boolean seedAdminEnabled,
            @Value("${attendance.seed-admin.email:admin@congty.com}") String seedAdminEmail,
            @Value("${attendance.seed-admin.password:}") String seedAdminPassword) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.seedAdminEnabled = seedAdminEnabled;
        this.seedAdminEmail = seedAdminEmail;
        this.seedAdminPassword = seedAdminPassword;
    }

    @Override
    public void run(String... args) {
        if (!seedAdminEnabled || userRepository.count() > 0) {
            return;
        }

        if (seedAdminPassword == null || seedAdminPassword.isBlank()) {
            logger.warn("Users table is empty but SEED_ADMIN_PASSWORD is not configured. Skipping default admin seed.");
            return;
        }

        User admin = new User();
        admin.setFullName("Quan Tri Vien (He Thong)");
        admin.setEmail(seedAdminEmail);
        admin.setPassword(passwordEncoder.encode(seedAdminPassword));
        admin.setRole("ROLE_ADMIN");
        admin.setStatus("ACTIVE");
        admin.setMustChangePassword(true);

        userRepository.save(admin);
        logger.info("Default admin account was created with email {}. Change its password after first login.",
                seedAdminEmail);
    }
}
