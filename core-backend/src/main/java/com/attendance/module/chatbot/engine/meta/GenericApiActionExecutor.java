package com.attendance.module.chatbot.engine.meta;

import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.model.ChatbotActionJob;
import com.attendance.module.chatbot.repository.ChatbotActionJobRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;

/**
 * Bộ thực thi duy nhất cho mọi hành động Meta-Tool:
 * lấy bản nháp theo draftId đã khóa userId phía server và gọi thẳng REST Endpoint gốc
 * bằng chính JWT của người dùng hiện tại (đi qua 100% @PreAuthorize, RBAC, Guard và AuditLog gốc).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GenericApiActionExecutor {

    private final PendingApiDraftStore draftStore;
    private final ChatbotActionJobRepository jobRepository;
    private final ObjectMapper objectMapper;

    @Value("${server.port:8080}")
    private int serverPort = 8080;

    private final RestTemplate restTemplate = new RestTemplate();

    public ChatbotActionJob executeDraft(String draftId, User currentUser, String authorizationHeader) {
        if (currentUser == null || currentUser.getId() == null) {
            throw new AppException(ErrorCode.UNAUTHENTICATED);
        }
        PendingApiDraftStore.PendingApiDraft draft = draftStore.findForUser(draftId, currentUser.getId())
                .orElseThrow(() -> new AppException(
                        ErrorCode.RESOURCE_NOT_FOUND,
                        "Bản đề xuất không tồn tại, đã được thực thi hoặc đã hết hạn. Vui lòng yêu cầu trợ lý chuẩn bị lại."));

        String url = "http://127.0.0.1:" + serverPort + draft.resolvedPath();
        HttpMethod method = HttpMethod.valueOf(draft.httpMethod().toUpperCase());

        HttpHeaders headers = new HttpHeaders();
        if (authorizationHeader != null && !authorizationHeader.isBlank()) {
            headers.set(HttpHeaders.AUTHORIZATION, authorizationHeader);
        }

        HttpEntity<?> entity;
        if (draft.multipart()) {
            headers.setContentType(MediaType.MULTIPART_FORM_DATA);
            MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
            if (draft.payload() != null) {
                draft.payload().forEach((k, v) -> {
                    if (v != null) {
                        form.add(k, String.valueOf(v));
                    }
                });
            }
            entity = new HttpEntity<>(form, headers);
        } else {
            headers.setContentType(MediaType.APPLICATION_JSON);
            entity = new HttpEntity<>(draft.payload(), headers);
        }

        String payloadJson = "{}";
        try {
            payloadJson = objectMapper.writeValueAsString(draft.payload());
        } catch (Exception ignored) { }

        try {
            ResponseEntity<String> resp = restTemplate.exchange(url, method, entity, String.class);
            // Chỉ xóa draft khi API thực sự thành công 2xx
            draftStore.remove(draftId);
            String successMsg = extractMessage(resp.getBody(), "Đã thực hiện thành công: " + draft.title());
            Timestamp now = Timestamp.from(Instant.now());
            ChatbotActionJob job = ChatbotActionJob.builder()
                    .trackingId(java.util.UUID.randomUUID().toString())
                    .userId(currentUser.getId())
                    .actionType(draft.operationId())
                    .payload(payloadJson)
                    .status("COMPLETED")
                    .errorMessage(successMsg)
                    .retryCount(0)
                    .createdAt(now)
                    .updatedAt(now)
                    .build();
            log.info("[META_API_EXECUTOR] Executed {} {} for userId={} -> HTTP {}",
                    draft.httpMethod(), draft.resolvedPath(), currentUser.getId(), resp.getStatusCode().value());
            return jobRepository.save(job);
        } catch (HttpStatusCodeException httpEx) {
            String errMsg = extractMessage(httpEx.getResponseBodyAsString(), "Yêu cầu chưa thể thực hiện (" + httpEx.getStatusCode().value() + ").");
            log.warn("[META_API_EXECUTOR] Failed {} {} for userId={} -> HTTP {}: {}",
                    draft.httpMethod(), draft.resolvedPath(), currentUser.getId(), httpEx.getStatusCode().value(), errMsg);
            try {
                Timestamp now = Timestamp.from(Instant.now());
                jobRepository.save(ChatbotActionJob.builder()
                        .trackingId(java.util.UUID.randomUUID().toString())
                        .userId(currentUser.getId())
                        .actionType(draft.operationId())
                        .payload(payloadJson)
                        .status("FAILED")
                        .errorMessage(errMsg)
                        .retryCount(0)
                        .createdAt(now)
                        .updatedAt(now)
                        .build());
            } catch (Exception ignored) { }
            throw new AppException(ErrorCode.VALIDATION_FAILED, errMsg);
        } catch (Exception ex) {
            log.error("[META_API_EXECUTOR] Unexpected error calling {} {}: {}", draft.httpMethod(), draft.resolvedPath(), ex.getMessage(), ex);
            throw new AppException(ErrorCode.INTERNAL_SERVER_ERROR, "Không thể kết nối xử lý yêu cầu: " + ex.getMessage());
        }
    }

    private String extractMessage(String body, String fallback) {
        if (body == null || body.isBlank()) {
            return fallback;
        }
        try {
            JsonNode root = objectMapper.readTree(body);
            if (root.has("message") && !root.get("message").asText().isBlank()) {
                return root.get("message").asText();
            }
        } catch (Exception ignored) { }
        return fallback;
    }
}
