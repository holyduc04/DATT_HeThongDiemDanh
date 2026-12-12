package com.attendance.exception;

import com.attendance.enums.ErrorCode;
import com.attendance.module.system.dto.ApiResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotWritableException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class GlobalExceptionHandlerStreamingTest {

    private GlobalExceptionHandler handler;

    @BeforeEach
    void setUp() {
        handler = new GlobalExceptionHandler();
    }

    @Test
    void handleGenericException_returnsNullForSockJsEventSource() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/ws-attendance/670/1gpknmki/eventsource");
        MockHttpServletResponse response = new MockHttpServletResponse();
        response.setContentType("text/event-stream;charset=UTF-8");

        ResponseEntity<ApiResponse<Object>> result = handler.handleGenericException(
                new RuntimeException("Client disconnected"), request, response);

        assertNull(result);
    }

    @Test
    void handleGenericException_returnsNullForNonJsonJavascriptContentType() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/some/streaming/endpoint");
        MockHttpServletResponse response = new MockHttpServletResponse();
        response.setContentType("application/javascript;charset=UTF-8");

        ResponseEntity<ApiResponse<Object>> result = handler.handleGenericException(
                new RuntimeException("Streaming error"), request, response);

        assertNull(result);
    }

    @Test
    void handleGenericException_returnsNullWhenResponseAlreadyCommitted() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/export");
        MockHttpServletResponse response = new MockHttpServletResponse();
        response.setCommitted(true);

        ResponseEntity<ApiResponse<Object>> result = handler.handleGenericException(
                new RuntimeException("Broken pipe"), request, response);

        assertNull(result);
    }

    @Test
    void handleGenericException_returnsNullForNotWritableAndAsyncNotUsableExceptions() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/leaves/my-requests");
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertNull(handler.handleGenericException(
                new HttpMessageNotWritableException("No converter"), request, response));
        assertNull(handler.handleGenericException(
                new AsyncRequestNotUsableException("Async closed"), request, response));
    }

    @Test
    void handleGenericException_returns500JsonForNormalRestApiError() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/leaves/my-requests");
        MockHttpServletResponse response = new MockHttpServletResponse();

        ResponseEntity<ApiResponse<Object>> result = handler.handleGenericException(
                new RuntimeException("Unexpected failure"), request, response);

        assertNotNull(result);
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, result.getStatusCode());
        assertNotNull(result.getBody());
        assertFalse(result.getBody().isSuccess());
        assertEquals(ErrorCode.INTERNAL_SERVER_ERROR.getCode(), result.getBody().getCode());
        assertEquals(ErrorCode.INTERNAL_SERVER_ERROR.getMessage(), result.getBody().getMessage());
    }
}
