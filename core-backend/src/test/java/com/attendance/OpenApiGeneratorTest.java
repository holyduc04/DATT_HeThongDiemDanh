package com.attendance;

import com.fasterxml.jackson.databind.ObjectMapper;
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
