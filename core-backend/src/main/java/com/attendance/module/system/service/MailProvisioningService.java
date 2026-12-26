package com.attendance.module.system.service;

import com.attendance.module.auth.repository.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;

import java.text.Normalizer;
import java.time.Duration;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

@Slf4j
@Service
public class MailProvisioningService {

    private final RestTemplate restTemplate;
    private final UserRepository userRepository;
    private final ObjectMapper objectMapper;
    private final Random random = new Random();

    @Value("${attendance.mailtm.enabled:false}")
    private boolean mailTmEnabled = false;

    @Value("${attendance.mailtm.api-url:https://api.mail.tm}")
    private String mailTmApiUrl = "https://api.mail.tm";

    @Value("${attendance.mailtm.default-domain:bugfoo.com}")
    private String defaultDomain = "bugfoo.com";

    @Value("${attendance.mail.internal-domain:company.local}")
    private String internalDomain = "company.local";

    @Value("${attendance.mail.default-password:Attendance@123}")
    private String defaultMailPassword = "Attendance@123";

    public MailProvisioningService(
            RestTemplateBuilder restTemplateBuilder,
            UserRepository userRepository,
            ObjectMapper objectMapper,
            @Value("${attendance.mailtm.connect-timeout-ms:3000}") long connectTimeoutMs,
            @Value("${attendance.mailtm.read-timeout-ms:5000}") long readTimeoutMs) {
        this.restTemplate = restTemplateBuilder
                .setConnectTimeout(Duration.ofMillis(connectTimeoutMs))
                .setReadTimeout(Duration.ofMillis(readTimeoutMs))
                .build();
        this.userRepository = userRepository;
        this.objectMapper = objectMapper;
    }

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ProvisionResult {
        private String assignedEmail;
        private String password;
        private boolean isExternalProvisioned;
    }

    public ProvisionResult provisionMailbox(String fullName, String employeeCode) {
        String baseUsername = generateBaseUsername(fullName);

        // Mặc định cấp phát đồng nhất theo domain nội bộ (@company.local); chỉ gọi Mail.tm khi bật cờ cấu hình
        if (mailTmEnabled) {
            String targetDomain = resolveAvailableDomain();

            // Thử cấp phát trên Mail.tm (retry tối đa 3 lần nếu trùng tên tài khoản)
            for (int attempt = 0; attempt < 3; attempt++) {
                String candidateUsername = buildCandidateUsername(baseUsername, employeeCode, attempt);
                String candidateEmail = candidateUsername + "@" + targetDomain;

                // Kiểm tra trong hệ thống nội bộ đã có email này chưa
                if (userRepository.findByEmailIgnoreCase(candidateEmail).isPresent()) {
                    log.info("Email {} đã tồn tại trong DB, thử tên khác...", candidateEmail);
                    continue;
                }

                try {
                    boolean created = createMailTmAccount(candidateEmail, defaultMailPassword);
                    if (created) {
                        log.info("Cấp phát thành công hòm thư Mail.tm: {}", candidateEmail);
                        return ProvisionResult.builder()
                                .assignedEmail(candidateEmail)
                                .password(defaultMailPassword)
                                .isExternalProvisioned(true)
                                .build();
                    }
                } catch (HttpStatusCodeException ex) {
                    if (ex.getStatusCode() == HttpStatus.UNPROCESSABLE_ENTITY) {
                        // 422: Account already exists trên mail.tm
                        log.warn("Tài khoản {} đã tồn tại trên Mail.tm (HTTP 422), đang thử lại với tên khác...", candidateEmail);
                    } else {
                        log.error("Lỗi HTTP khi gọi Mail.tm: {} - {}", ex.getStatusCode(), ex.getResponseBodyAsString());
                        break;
                    }
                } catch (Exception ex) {
                    log.warn("Không thể kết nối tới Mail.tm ({}): {}", ex.getClass().getSimpleName(), ex.getMessage());
                    break;
                }
            }
        }

        // Cấp phát hòm thư nội bộ đồng nhất (@company.local)
        String internalEmail = fallbackInternalEmail(baseUsername, employeeCode);
        log.info("Cấp phát hòm thư nội bộ: {}", internalEmail);
        return ProvisionResult.builder()
                .assignedEmail(internalEmail)
                .password(defaultMailPassword)
                .isExternalProvisioned(false)
                .build();
    }

    private String fallbackInternalEmail(String baseUsername, String employeeCode) {
        for (int i = 0; i < 10; i++) {
            String candidate = (i == 0)
                    ? baseUsername + "@" + internalDomain
                    : buildCandidateUsername(baseUsername, employeeCode, i) + "@" + internalDomain;
            if (userRepository.findByEmailIgnoreCase(candidate).isEmpty()) {
                return candidate;
            }
        }
        return baseUsername + "." + (System.currentTimeMillis() % 10000) + "@" + internalDomain;
    }

    public String generateBaseUsername(String fullName) {
        if (fullName == null || fullName.isBlank()) {
            return "user";
        }
        String normalized = removeVietnameseDiacritics(fullName).trim().toLowerCase(Locale.ROOT);
        String[] words = normalized.split("\\s+");
        if (words.length == 0) {
            return "user";
        }
        if (words.length == 1) {
            String sanitized = sanitizeUsername(words[0]);
            return sanitized.isEmpty() ? "user" : sanitized;
        }
        String lastName = sanitizeUsername(words[0]);
        String firstName = sanitizeUsername(words[words.length - 1]);
        if (firstName.isEmpty() && lastName.isEmpty()) {
            return "user";
        }
        if (firstName.isEmpty()) return lastName;
        if (lastName.isEmpty()) return firstName;
        return firstName + "." + lastName;
    }

    private String buildCandidateUsername(String baseUsername, String employeeCode, int attempt) {
        if (attempt == 0) {
            return baseUsername;
        }
        if (attempt == 1 && employeeCode != null && !employeeCode.isBlank()) {
            String sanitizedCode = sanitizeUsername(employeeCode).toLowerCase(Locale.ROOT);
            if (!sanitizedCode.isEmpty()) {
                return baseUsername + "." + sanitizedCode;
            }
        }
        int randomNum = 100 + random.nextInt(900);
        return baseUsername + "." + randomNum;
    }

    private String sanitizeUsername(String input) {
        if (input == null) return "";
        return input.replaceAll("[^a-z0-9]", "");
    }

    private String removeVietnameseDiacritics(String text) {
        if (text == null) return "";
        String step1 = text.replace("đ", "d").replace("Đ", "D");
        String nfd = Normalizer.normalize(step1, Normalizer.Form.NFD);
        return nfd.replaceAll("\\p{M}", "");
    }

    private String resolveAvailableDomain() {
        try {
            String url = mailTmApiUrl.replaceAll("/+$", "") + "/domains";
            HttpHeaders headers = new HttpHeaders();
            headers.setAccept(MediaType.parseMediaTypes("application/json"));
            HttpEntity<Void> entity = new HttpEntity<>(headers);

            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.GET, entity, String.class);
            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                JsonNode root = objectMapper.readTree(response.getBody());
                JsonNode members = root.path("hydra:member");
                if (members.isArray()) {
                    for (JsonNode member : members) {
                        if (member.path("isActive").asBoolean(true)) {
                            String domain = member.path("domain").asText(null);
                            if (domain != null && !domain.isBlank()) {
                                return domain;
                            }
                        }
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("Không lấy được danh sách domain từ Mail.tm ({}), dùng default {}: {}",
                    ex.getClass().getSimpleName(), defaultDomain, ex.getMessage());
        }
        return defaultDomain;
    }

    private boolean createMailTmAccount(String address, String password) {
        String url = mailTmApiUrl.replaceAll("/+$", "") + "/accounts";
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setAccept(MediaType.parseMediaTypes("application/json"));

        Map<String, String> requestBody = new HashMap<>();
        requestBody.put("address", address);
        requestBody.put("password", password);

        HttpEntity<Map<String, String>> requestEntity = new HttpEntity<>(requestBody, headers);
        ResponseEntity<String> response = restTemplate.postForEntity(url, requestEntity, String.class);
        return response.getStatusCode() == HttpStatus.CREATED || response.getStatusCode().is2xxSuccessful();
    }
}
