package com.attendance;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public class OpenApiGeneratorTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    public void generateOpenApiDocumentation() throws Exception {
        System.out.println("=== BAT DAU SINH TAI LIEU OPENAPI 3.0 ===");

        // 1. Fetch JSON OpenAPI and format (pretty-print)
        MvcResult jsonResult = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn();
        String jsonRaw = jsonResult.getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode document = objectMapper.readTree(jsonRaw);
        assertEquals("#/components/schemas/PolicyRequest", document.at(
                "/paths/~1api~1v1~1policies/post/requestBody/content/application~1json/schema/$ref").asText());
        assertTrue(document.at("/components/schemas/PolicyRequest/properties/title").isObject());
        assertFalse(document.at("/components/schemas/PolicyRequest/properties/holidayName").isObject());
        assertTrue(document.at("/paths/~1api~1v1~1admin~1face~1extract/post/requestBody/content/multipart~1form-data").isObject());
        for (JsonNode parameter : document.at("/paths/~1api~1v1~1reports~1download/get/parameters")) {
            if (java.util.Set.of("startDate", "endDate").contains(parameter.path("name").asText()))
                assertEquals("date", parameter.at("/schema/format").asText());
        }
        assertEquals("#/components/schemas/JobTitleRequest", document.at(
                "/paths/~1api~1v1~1job-titles/post/requestBody/content/application~1json/schema/$ref").asText());
        assertEquals("#/components/schemas/ApiResponseJobTitleResponse", document.at(
                "/paths/~1api~1v1~1job-titles/post/responses/200/content/*~1*/schema/$ref").asText());
        assertTrue(document.at("/components/schemas/JobTitleRequest/properties/titleCode").isObject());
        assertTrue(document.at("/components/schemas/JobTitleResponse/properties/titleName").isObject());
        assertFalse(document.at("/components/schemas/JobTitleRequest/properties/defaultRole").isObject());
        assertFalse(document.at("/components/schemas/JobTitleResponse/properties/defaultRole").isObject());
        assertTrue(document.at("/components/schemas/RoleCompensationPolicyRequest/properties/domain").isObject());
        assertTrue(document.at("/components/schemas/RoleCompensationPolicyView/properties/domain").isObject());
        assertTrue(document.at("/components/schemas/RoleOptionView/properties/roleId").isObject());
        assertEquals("date", document.at("/paths/~1api~1v1~1schedules/get/parameters/0/schema/format").asText());
        assertEquals("date", document.at("/paths/~1api~1v1~1schedules/get/parameters/1/schema/format").asText());
        assertEquals("date", document.at("/paths/~1api~1v1~1schedules/delete/parameters/1/schema/format").asText());
        assertTrue(document.at("/components/schemas/DepartmentMemberResponseDTO/properties/fullName").isObject());
        assertFalse(document.at("/components/schemas/DepartmentMemberResponseDTO/properties/citizenId").isObject());
        assertEquals("#/components/schemas/ApiResponseRemoteAttendanceResponseDTO", document.at(
                "/paths/~1api~1v1~1attendance~1remote-check-in/post/responses/200/content/*~1*/schema/$ref").asText());
        assertEquals("#/components/schemas/ApiResponseAttendanceCorrectionResponseDTO", document.at(
                "/paths/~1api~1v1~1corrections~1submit/post/responses/200/content/*~1*/schema/$ref").asText());
        assertEquals("#/components/schemas/ApiResponseListAttendanceCorrectionResponseDTO", document.at(
                "/paths/~1api~1v1~1corrections~1my-requests/get/responses/200/content/*~1*/schema/$ref").asText());
        assertTrue(document.at("/paths/~1api~1v1~1shift-requests~1{id}~1cancel/put").isObject());
        assertTrue(document.at("/paths/~1api~1v1~1corrections~1{id}~1cancel/put").isObject());
        assertTrue(document.at("/paths/~1api~1v1~1salary-advances~1{id}~1cancel/put").isObject());
        assertTrue(document.at("/paths/~1api~1v1~1attendance~1remote-check-in~1{id}~1cancel/put").isObject());
        assertTrue(document.at("/paths/~1api~1v1~1chatbot~1actions~1{jobId}~1cancel/put").isObject());
        Object jsonNode = objectMapper.readValue(jsonRaw, Object.class);
        String jsonPretty = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(jsonNode);

        // 2. Fetch YAML OpenAPI
        MvcResult yamlResult = mockMvc.perform(get("/v3/api-docs.yaml"))
                .andExpect(status().isOk())
                .andReturn();
        String yamlContent = yamlResult.getResponse().getContentAsString(StandardCharsets.UTF_8);

        // 3. Save to root directory
        Path rootDir = Paths.get("..").toAbsolutePath().normalize();
        Path rootJson = rootDir.resolve("openapi.json");
        Path rootYaml = rootDir.resolve("openapi.yaml");

        Files.writeString(rootJson, jsonPretty, StandardCharsets.UTF_8);
        Files.writeString(rootYaml, yamlContent, StandardCharsets.UTF_8);

        // 4. Save to core-backend directory as well
        Path backendJson = Paths.get("openapi.json").toAbsolutePath().normalize();
        Path backendYaml = Paths.get("openapi.yaml").toAbsolutePath().normalize();

        Files.writeString(backendJson, jsonPretty, StandardCharsets.UTF_8);
        Files.writeString(backendYaml, yamlContent, StandardCharsets.UTF_8);

        System.out.println("✅ Da sinh thanh cong openapi.json (pretty-printed) tai: " + rootJson);
        System.out.println("✅ Da sinh thanh cong openapi.yaml tai: " + rootYaml);
        System.out.println("=== HOAN TAT SINH TAI LIEU OPENAPI ===");
    }
}
