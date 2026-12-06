package com.attendance.module.attendance.service;

import com.attendance.enums.FaceVerifyResult;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class FaceAiClient {

    private final RestTemplate restTemplate;
    private final String baseUrl;
    private final String apiKey;

    public FaceAiClient(
            RestTemplateBuilder restTemplateBuilder,
            @Value("${attendance.ai.base-url:http://localhost:5000}") String baseUrl,
            @Value("${attendance.ai.api-key:attendance-local-dev-key}") String apiKey,
            @Value("${attendance.ai.connect-timeout-ms:3000}") long connectTimeoutMs,
            @Value("${attendance.ai.read-timeout-ms:15000}") long readTimeoutMs) {
        this.restTemplate = restTemplateBuilder
                .setConnectTimeout(Duration.ofMillis(connectTimeoutMs))
                .setReadTimeout(Duration.ofMillis(readTimeoutMs))
                .build();
        this.baseUrl = trimTrailingSlash(baseUrl);
        this.apiKey = apiKey;
    }

    public Map<String, Object> extractFace(MultipartFile image) throws IOException {
        HttpHeaders headers = createAuthenticatedHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);

        ByteArrayResource imageResource = new ByteArrayResource(image.getBytes()) {
            @Override
            public String getFilename() {
                return image.getOriginalFilename() != null ? image.getOriginalFilename() : "face-image.jpg";
            }
        };

        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("image", imageResource);

        HttpEntity<MultiValueMap<String, Object>> request = new HttpEntity<>(body, headers);
        ResponseEntity<Map<String, Object>> response = restTemplate.exchange(
                baseUrl + "/api/v1/extract-face",
                HttpMethod.POST,
                request,
                new ParameterizedTypeReference<Map<String, Object>>() {
                });

        if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
            throw new RestClientException("AI service extract-face failed with status " + response.getStatusCode());
        }

        return response.getBody();
    }

    public Map<String, Object> extractFaceBase64(String imageBase64) {
        if (imageBase64 == null || imageBase64.isEmpty()) return null;

        try {
            String[] parts = imageBase64.split(",");
            String imageString = parts.length > 1 ? parts[1] : parts[0];
            byte[] imageBytes = java.util.Base64.getDecoder().decode(imageString);

            HttpHeaders headers = createAuthenticatedHeaders();
            headers.setContentType(MediaType.MULTIPART_FORM_DATA);

            ByteArrayResource imageResource = new ByteArrayResource(imageBytes) {
                @Override
                public String getFilename() {
                    return "face-image.jpg";
                }
            };

            MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
            body.add("image", imageResource);

            HttpEntity<MultiValueMap<String, Object>> request = new HttpEntity<>(body, headers);
            ResponseEntity<Map<String, Object>> response = restTemplate.exchange(
                    baseUrl + "/api/v1/extract-face",
                    HttpMethod.POST,
                    request,
                    new ParameterizedTypeReference<Map<String, Object>>() {
                    });

            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                return response.getBody();
            }
        } catch (Exception e) {
            System.err.println("AI Service Error (extractFaceBase64): " + e.getMessage());
        }
        return null;
    }

    /**
     * Passive liveness (case C4): nguoi that vs anh in / video phat lai.
     * Tra MATCH khi live (cho di tiep sang verify 1:1), SPOOF khi gia mao,
     * NO_FACE / MULTI_FACE / AI_DOWN nhu verify thuong.
     */
    public FaceVerifyResult verifyLiveness(String imageBase64) {
        HttpHeaders headers = createAuthenticatedHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        Map<String, Object> requestBody = new HashMap<>();
        requestBody.put("image_base64", imageBase64);

        HttpEntity<Map<String, Object>> request = new HttpEntity<>(requestBody, headers);
        try {
            ResponseEntity<Map<String, Object>> response = restTemplate.exchange(
                    baseUrl + "/api/v1/liveness",
                    HttpMethod.POST,
                    request,
                    new ParameterizedTypeReference<Map<String, Object>>() {
                    });

            if (response.getStatusCode() == HttpStatus.OK && response.getBody() != null) {
                return Boolean.TRUE.equals(response.getBody().get("live"))
                        ? FaceVerifyResult.MATCH
                        : FaceVerifyResult.SPOOF;
            }
        } catch (RestClientResponseException e) {
            String body = e.getResponseBodyAsString();
            if (body != null) {
                if (body.contains("\"MULTI_FACE\"")) return FaceVerifyResult.MULTI_FACE;
                if (body.contains("\"OCCLUDED\"")) return FaceVerifyResult.OCCLUDED;
                if (body.contains("\"NO_FACE\"")) return FaceVerifyResult.NO_FACE;
            }
        } catch (Exception e) {
            System.err.println("AI Service Error (liveness): " + e.getMessage());
        }
        return FaceVerifyResult.AI_DOWN;
    }

    public boolean verifyFace(String imageBase64, List<Double> knownEncoding) {
        return verifyFaceDetailed(imageBase64, knownEncoding) == FaceVerifyResult.MATCH;
    }

    /**
     * Verify chi tiết, phân biệt đúng bản chất lỗi (mục A1 tài liệu edge-cases):
     * sai mặt (MISMATCH) vs không thấy mặt (NO_FACE) vs nhiều mặt (MULTI_FACE)
     * vs che mặt (OCCLUDED, case C8) vs AI sập/timeout (AI_DOWN).
     * Hàm cũ verifyFace giữ nguyên để không vỡ caller.
     */
    public FaceVerifyResult verifyFaceDetailed(String imageBase64, List<Double> knownEncoding) {
        HttpHeaders headers = createAuthenticatedHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        Map<String, Object> requestBody = new HashMap<>();
        requestBody.put("image_base64", imageBase64);
        requestBody.put("known_encoding", knownEncoding);

        HttpEntity<Map<String, Object>> request = new HttpEntity<>(requestBody, headers);
        try {
            ResponseEntity<Map<String, Object>> response = restTemplate.exchange(
                    baseUrl + "/api/v1/verify-face",
                    HttpMethod.POST,
                    request,
                    new ParameterizedTypeReference<Map<String, Object>>() {
                    });

            if (response.getStatusCode() == HttpStatus.OK && response.getBody() != null) {
                return Boolean.TRUE.equals(response.getBody().get("match"))
                        ? FaceVerifyResult.MATCH
                        : FaceVerifyResult.MISMATCH;
            }
        } catch (RestClientResponseException e) {
            // AI trả 4xx có body {"error": CODE, ...} — đọc CODE để phân loại.
            String body = e.getResponseBodyAsString();
            if (body != null) {
                if (body.contains("\"MULTI_FACE\"")) return FaceVerifyResult.MULTI_FACE;
                if (body.contains("\"OCCLUDED\"")) return FaceVerifyResult.OCCLUDED;
                if (body.contains("\"NO_FACE\"")) return FaceVerifyResult.NO_FACE;
            }
        } catch (Exception e) {
            System.err.println("AI Service Error: " + e.getMessage());
        }
        return FaceVerifyResult.AI_DOWN;
    }

    /**
     * Single-Pass Verify (Milestone 2):
     * Gọi endpoint gộp /api/v1/verify thực thi trọn gói pipeline:
     * Decode Base64 1 lần -> HOG Face Detection 1 lần -> Kiểm tra che phủ (OCCLUDED)
     * -> Passive Liveness (SPOOF) -> Trích xuất FaceEmbedder (MATCH/MISMATCH).
     * Giảm 50% call mạng nội bộ và triệt tiêu lỗi nghịch đảo pipeline C8 vs C4.
     */
    public FaceVerifyResult verifySinglePass(String imageBase64, List<Double> knownEncoding) {
        return verifySinglePass(imageBase64, knownEncoding, null);
    }

    public record BatchVerifyOutcome(FaceVerifyResult result, Integer bestFrameIndex) {}

    public BatchVerifyOutcome verifyBatch(List<String> frames, List<Double> knownEncoding) {
        if (frames == null || frames.isEmpty()) {
            return new BatchVerifyOutcome(FaceVerifyResult.NO_FACE, null);
        }
        HttpHeaders headers = createAuthenticatedHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        Map<String, Object> requestBody = new HashMap<>();
        requestBody.put("frames", frames);
        requestBody.put("known_encoding", knownEncoding);

        HttpEntity<Map<String, Object>> request = new HttpEntity<>(requestBody, headers);
        try {
            ResponseEntity<Map<String, Object>> response = restTemplate.exchange(
                    baseUrl + "/api/v1/verify-batch",
                    HttpMethod.POST,
                    request,
                    new ParameterizedTypeReference<Map<String, Object>>() {
                    });
            Map<String, Object> body = response.getBody();
            if (body != null) {
                FaceVerifyResult result = mapVerifyBody(body);
                Object idxObj = body.get("best_frame_index");
                Integer bestIdx = idxObj instanceof Number n ? n.intValue() : null;
                return new BatchVerifyOutcome(result, bestIdx);
            }
        } catch (RestClientResponseException e) {
            String raw = e.getResponseBodyAsString();
            FaceVerifyResult mapped = mapVerifyErrorString(raw);
            if (mapped != null) {
                return new BatchVerifyOutcome(mapped, null);
            }
        } catch (Exception e) {
            System.err.println("AI Service Error (verifyBatch): " + e.getMessage());
        }
        return new BatchVerifyOutcome(FaceVerifyResult.AI_DOWN, null);
    }

    private FaceVerifyResult mapVerifyBody(Map<String, Object> body) {
        String status = body.get("status") == null ? null : body.get("status").toString();
        if ("MATCH".equalsIgnoreCase(status) || Boolean.TRUE.equals(body.get("match"))) {
            return FaceVerifyResult.MATCH;
        }
        if ("SPOOF_SUSPECTED".equalsIgnoreCase(status) || "SPOOF".equalsIgnoreCase(status)
                || Boolean.FALSE.equals(body.get("is_real"))) {
            return FaceVerifyResult.SPOOF;
        }
        if ("MULTI_FACE".equalsIgnoreCase(status)) return FaceVerifyResult.MULTI_FACE;
        if ("OCCLUDED".equalsIgnoreCase(status)) return FaceVerifyResult.OCCLUDED;
        if ("NO_FACE".equalsIgnoreCase(status)) return FaceVerifyResult.NO_FACE;
        return FaceVerifyResult.MISMATCH;
    }

    private FaceVerifyResult mapVerifyErrorString(String body) {
        if (body == null) return null;
        if (body.contains("\"MULTI_FACE\"")) return FaceVerifyResult.MULTI_FACE;
        if (body.contains("\"OCCLUDED\"")) return FaceVerifyResult.OCCLUDED;
        if (body.contains("\"NO_FACE\"")) return FaceVerifyResult.NO_FACE;
        if (body.contains("\"SPOOF\"") || body.contains("\"SPOOF_SUSPECTED\"")) return FaceVerifyResult.SPOOF;
        if (body.contains("\"MISMATCH\"")) return FaceVerifyResult.MISMATCH;
        return null;
    }

    public FaceVerifyResult verifySinglePass(String imageBase64, List<Double> knownEncoding, String embedderType) {
        HttpHeaders headers = createAuthenticatedHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        Map<String, Object> requestBody = new HashMap<>();
        requestBody.put("image_base64", imageBase64);
        requestBody.put("known_encoding", knownEncoding);
        if (embedderType != null && !embedderType.isBlank()) {
            requestBody.put("embedder_type", embedderType);
        }

        HttpEntity<Map<String, Object>> request = new HttpEntity<>(requestBody, headers);
        try {
            ResponseEntity<Map<String, Object>> response = restTemplate.exchange(
                    baseUrl + "/api/v1/verify",
                    HttpMethod.POST,
                    request,
                    new ParameterizedTypeReference<Map<String, Object>>() {
                    });

            if (response.getStatusCode() == HttpStatus.OK && response.getBody() != null) {
                Map<String, Object> body = response.getBody();
                String status = (String) body.get("status");
                if ("MATCH".equalsIgnoreCase(status) || Boolean.TRUE.equals(body.get("match"))) {
                    return FaceVerifyResult.MATCH;
                }
                if ("SPOOF_SUSPECTED".equalsIgnoreCase(status) || "SPOOF".equalsIgnoreCase(status)
                        || Boolean.FALSE.equals(body.get("is_real"))) {
                    return FaceVerifyResult.SPOOF;
                }
                return FaceVerifyResult.MISMATCH;
            }
        } catch (RestClientResponseException e) {
            String body = e.getResponseBodyAsString();
            if (body != null) {
                if (body.contains("\"MULTI_FACE\"")) return FaceVerifyResult.MULTI_FACE;
                if (body.contains("\"OCCLUDED\"")) return FaceVerifyResult.OCCLUDED;
                if (body.contains("\"NO_FACE\"")) return FaceVerifyResult.NO_FACE;
                if (body.contains("\"SPOOF\"") || body.contains("\"SPOOF_SUSPECTED\"")) return FaceVerifyResult.SPOOF;
                if (body.contains("\"MISMATCH\"")) return FaceVerifyResult.MISMATCH;
            }
        } catch (Exception e) {
            System.err.println("AI Service Error (verifySinglePass): " + e.getMessage());
        }
        return FaceVerifyResult.AI_DOWN;
    }

    private HttpHeaders createAuthenticatedHeaders() {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("AI_SERVICE_API_KEY is not configured");
        }
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-API-Key", apiKey);
        return headers;
    }

    private String trimTrailingSlash(String value) {
        if (value == null || value.isBlank()) {
            return "http://localhost:5000";
        }
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }
}
