package com.saravanjs.shop;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.json.JsonMapper;
import org.springframework.test.web.servlet.MockMvc;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ActiveProfiles({"local-noauth", "demo"})
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:local-noauth-test;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class LocalNoAuthTest {
    @Autowired WebApplicationContext webContext;

    @Test
    void noLoginRequiredAndWritesUseSystemAuditor() throws Exception {
        var mvc = MockMvcBuilders.webAppContextSetup(webContext).apply(springSecurity()).build();
        mvc.perform(get("/api/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(7))
                .andExpect(jsonPath("$[0].updatedBy").value("System"));
        var response = mvc.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sku\":\"LOCAL-TEST\",\"name\":\"Local test\",\"price\":10}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.updatedBy").value("System"))
                .andExpect(jsonPath("$.approvalFlag").value("DRAFT"))
                .andReturn().getResponse();
        long id = JsonMapper.builder().build().readTree(response.getContentAsString()).path("id").asLong();
        mvc.perform(post("/api/products/{id}/approve", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvalFlag").value("APPROVED"))
                .andExpect(jsonPath("$.updatedBy").value("System"));
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.security").doesNotExist());
        mvc.perform(get("/api/products").with(request -> {
            request.setRemoteAddr("192.0.2.1");
            return request;
        })).andExpect(status().isForbidden());
        mvc.perform(post("/api/products/{id}/approve", id).header("Origin", "https://example.invalid"))
                .andExpect(status().isForbidden());
        replaySystemCollection(mvc);
    }

    private void replaySystemCollection(MockMvc mvc) throws Exception {
        var mapper = JsonMapper.builder().build();
        var collection = mapper.readTree(Files.readString(Path.of("postman/ShoppingCart.System.postman_collection.json")));
        Map<String, String> variables = new HashMap<>();
        for (var variable : collection.path("variable")) {
            if (!variable.path("value").asText().isEmpty()) {
                variables.put(variable.path("key").asText(), variable.path("value").asText());
            }
        }
        assertThat(variables.get("userId")).isEqualTo("System");
        assertThat(collection.path("auth").path("type").asText()).isEqualTo("noauth");
        var statusPattern = Pattern.compile("pm\\.response\\.to\\.have\\.status\\((\\d+)\\)");
        var capturePattern = Pattern.compile("pm\\.collectionVariables\\.set\\(\"(\\w+)\", data\\.([\\w.\\[\\]]+)\\);");
        int count = 0;
        for (var folder : collection.path("item")) {
            for (var item : folder.path("item")) {
                var request = item.path("request");
                var name = folder.path("name").asText() + " / " + item.path("name").asText();
                assertThat(request.path("auth").path("type").asText()).as(name).isEqualTo("noauth");
                var method = HttpMethod.valueOf(request.path("method").asText());
                var url = resolve(request.path("url").asText().replace("{{baseUrl}}", ""), variables);
                var builder = request(method, url);
                if (request.has("body")) {
                    builder.contentType(MediaType.APPLICATION_JSON)
                            .content(resolve(request.path("body").path("raw").asText(), variables));
                }
                StringBuilder script = new StringBuilder();
                for (var event : item.path("event")) {
                    if ("test".equals(event.path("listen").asText())) {
                        for (var line : event.path("script").path("exec")) script.append(line.asText()).append('\n');
                    }
                }
                var expected = statusPattern.matcher(script);
                assertThat(expected.find()).as(name + " declares status").isTrue();
                int expectedStatus = Integer.parseInt(expected.group(1));
                var response = mvc.perform(builder).andReturn().getResponse();
                assertThat(response.getStatus()).as(name + ": " + response.getContentAsString()).isEqualTo(expectedStatus);
                var captures = capturePattern.matcher(script);
                while (captures.find()) {
                    var json = mapper.readTree(response.getContentAsString());
                    var pointer = "/" + captures.group(2).replace(".", "/").replace("[", "/").replace("]", "");
                    assertThat(json.at(pointer).isValueNode()).as(name + " captures " + pointer).isTrue();
                    variables.put(captures.group(1), json.at(pointer).asText());
                }
                if ((expectedStatus == 200 || expectedStatus == 201) && script.toString().contains("data.updatedBy")) {
                    var json = mapper.readTree(response.getContentAsString());
                    assertThat(json.path("updatedBy").asText()).as(name + " auditor").isEqualTo("System");
                }
                count++;
            }
        }
        assertThat(count).isEqualTo(47);
    }

    private String resolve(String text, Map<String, String> variables) {
        for (var variable : variables.entrySet()) text = text.replace("{{" + variable.getKey() + "}}", variable.getValue());
        text = text.replace("{{$guid}}", UUID.randomUUID().toString());
        assertThat(text).doesNotContain("{{");
        return text;
    }
}
