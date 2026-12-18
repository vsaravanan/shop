package com.saravanjs.shop;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.json.JsonMapper;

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
                .andExpect(jsonPath("$[0].updatedBy").value("system"));
        var response = mvc.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sku\":\"LOCAL-TEST\",\"name\":\"Local test\",\"price\":10}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.updatedBy").value("system"))
                .andExpect(jsonPath("$.approvalFlag").value("DRAFT"))
                .andReturn().getResponse();
        long id = JsonMapper.builder().build().readTree(response.getContentAsString()).path("id").asLong();
        mvc.perform(post("/api/products/{id}/approve", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvalFlag").value("APPROVED"))
                .andExpect(jsonPath("$.updatedBy").value("system"));
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.security").doesNotExist());
        mvc.perform(get("/api/products").with(request -> {
            request.setRemoteAddr("192.0.2.1");
            return request;
        })).andExpect(status().isForbidden());
        mvc.perform(post("/api/products/{id}/approve", id).header("Origin", "https://example.invalid"))
                .andExpect(status().isForbidden());
    }
}
