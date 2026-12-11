package com.attendance.module.attendance.service;

import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class FaceAiClientTest {

    private FaceAiClient client;
    private MockRestServiceServer mockServer;

    @BeforeEach
    void setUp() {
        client = new FaceAiClient(
                new RestTemplateBuilder(),
                "http://ai.local:5000",
                "test-api-key",
                3000,
                30000);
        RestTemplate restTemplate = (RestTemplate) ReflectionTestUtils.getField(client, "restTemplate");
        mockServer = MockRestServiceServer.bindTo(restTemplate).build();
    }

    @Test
    void extractFaceBase64DecodesMimeBase64WithNewlines() {
        String rawBase64 = Base64.getMimeEncoder(8, "\n".getBytes(StandardCharsets.UTF_8))
                .encodeToString("fake-jpeg-bytes".getBytes(StandardCharsets.UTF_8));
        mockServer.expect(requestTo("http://ai.local:5000/api/v1/extract-face"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"status\":\"success\",\"vector_dim\":512}", MediaType.APPLICATION_JSON));

        Map<String, Object> result = client.extractFaceBase64("data:image/jpeg;base64,\n" + rawBase64);

        assertNotNull(result);
        assertEquals(512, ((Number) result.get("vector_dim")).intValue());
        mockServer.verify();
    }

    @Test
    void extractFaceMapsAiClientErrorsToPreciseAppExceptions() throws Exception {
        MockMultipartFile file = new MockMultipartFile("image", "photo.jpg", "image/jpeg", new byte[]{1, 2, 3});

        mockServer.expect(requestTo("http://ai.local:5000/api/v1/extract-face"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":\"NO_FACE\",\"message\":\"No face found\"}"));
        AppException noFace = assertThrows(AppException.class, () -> client.extractFace(file));
        assertEquals(ErrorCode.FACE_NOT_DETECTED, noFace.getErrorCode());

        mockServer.reset();
        mockServer.expect(requestTo("http://ai.local:5000/api/v1/extract-face"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":\"MULTI_FACE\",\"message\":\"Multiple faces found\"}"));
        AppException multiFace = assertThrows(AppException.class, () -> client.extractFace(file));
        assertEquals(ErrorCode.MULTIPLE_FACES_DETECTED, multiFace.getErrorCode());

        mockServer.reset();
        mockServer.expect(requestTo("http://ai.local:5000/api/v1/extract-face"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":\"Unauthorized\"}"));
        AppException unauthorized = assertThrows(AppException.class, () -> client.extractFace(file));
        assertEquals(ErrorCode.AI_SERVICE_UNAVAILABLE, unauthorized.getErrorCode());
    }

    @Test
    void extractFaceBase64ThrowsAiServiceUnavailableOnConnectionFailure() {
        mockServer.expect(requestTo("http://ai.local:5000/api/v1/extract-face"))
                .andRespond(req -> {
                    throw new ResourceAccessException("Connection refused");
                });

        AppException ex = assertThrows(AppException.class,
                () -> client.extractFaceBase64("data:image/jpeg;base64,abc123=="));
        assertEquals(ErrorCode.AI_SERVICE_UNAVAILABLE, ex.getErrorCode());
    }
}
