package com.koonage.servicerequests;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;
import com.koonage.servicerequests.support.PostgresTestcontainersConfiguration;

@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainersConfiguration.class)
@ActiveProfiles("test")
class CategoryIntegrationTest {

    @Autowired
    MockMvc mvc;

    String adminToken;

    @BeforeEach
    void logInAdministrator() throws Exception {
        adminToken = login("admin@koonage.test", "AdminPassw0rd");
    }

    @Test
    void administratorCreatesACategoryThatIsImmediatelyUsable() throws Exception {
        String name = "Printing " + UUID.randomUUID().toString().substring(0, 8);
        Integer id = JsonPath.read(create("  " + name + "  ", adminToken)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value(name))
                .andReturn().getResponse().getContentAsString(), "$.id");

        String customer = registerAndLogin();
        perform(get("/api/v1/categories"), customer)
                .andExpect(jsonPath("$[*].name", Matchers.hasItem(name)));
        perform(post("/api/v1/requests").content("""
                {"title": "Printer out of toner", "description": "The printer needs a new cartridge.",
                 "categoryId": %d, "priority": "LOW"}""".formatted(id)), customer)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.category.name").value(name));
    }

    @Test
    void namesAreUniqueRegardlessOfCase() throws Exception {
        String name = "Facilities " + UUID.randomUUID().toString().substring(0, 8);
        create(name, adminToken).andExpect(status().isCreated());
        create(name.toUpperCase(), adminToken).andExpect(status().isConflict());
        create("hardware", adminToken).andExpect(status().isConflict());
    }

    @Test
    void renameIsReflectedOnExistingRequests() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        int id = createId("Old Name " + suffix);
        String customer = registerAndLogin();
        String requestId = createRequest(customer, id);

        rename(id, "New Name " + suffix).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("New Name " + suffix));
        perform(get("/api/v1/requests/{id}", requestId), customer)
                .andExpect(jsonPath("$.category.name").value("New Name " + suffix));

        rename(id, "new name " + suffix).andExpect(status().isOk());
        rename(id, "HARDWARE").andExpect(status().isConflict());
        rename(id, " ").andExpect(status().isBadRequest());
        rename(999_999, "Nowhere " + suffix).andExpect(status().isNotFound());
    }

    @Test
    void deactivatedCategoryIsHiddenAndBlockedForNewRequestsButKeptOnExistingOnes() throws Exception {
        String name = "Seasonal " + UUID.randomUUID().toString().substring(0, 8);
        int id = createId(name);
        String customer = registerAndLogin();
        String requestId = createRequest(customer, id);

        setActive(id, false).andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        perform(get("/api/v1/categories"), customer).andExpect(jsonPath("$[*].name", Matchers.not(Matchers.hasItem(name))));
        perform(get("/api/v1/admin/categories"), adminToken)
                .andExpect(jsonPath("$[?(@.id == %d)].active".formatted(id)).value(Matchers.contains(false)));
        perform(post("/api/v1/requests").content(requestBody(id)), customer)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("categoryId"));
        perform(get("/api/v1/requests/{id}", requestId), customer)
                .andExpect(jsonPath("$.category.name").value(name));
        perform(get("/api/v1/requests").param("categoryId", String.valueOf(id)), adminToken)
                .andExpect(jsonPath("$.totalElements").value(1));
        setActive(id, false).andExpect(status().isOk());

        setActive(id, true).andExpect(status().isOk()).andExpect(jsonPath("$.active").value(true));
        perform(post("/api/v1/requests").content(requestBody(id)), customer).andExpect(status().isCreated());
        setActive(999_999, false).andExpect(status().isNotFound());
    }

    @Test
    void onlyAdministratorsCanRenameDeactivateOrListAllCategories() throws Exception {
        int id = createId("Guarded " + UUID.randomUUID().toString().substring(0, 8));
        String customer = registerAndLogin();
        perform(patch("/api/v1/categories/{id}", id).content("{\"name\": \"Hijacked\"}"), customer)
                .andExpect(status().isForbidden());
        perform(patch("/api/v1/categories/{id}/active", id).content("{\"active\": false}"), customer)
                .andExpect(status().isForbidden());
        perform(get("/api/v1/admin/categories"), customer).andExpect(status().isForbidden());
    }

    @Test
    void everyCategoryChangeIsAuditedWithItsActor() throws Exception {
        String adminId = JsonPath.read(perform(get("/api/v1/users/me"), adminToken).andReturn().getResponse()
                .getContentAsString(), "$.id");
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        int id = JsonPath.read(perform(post("/api/v1/categories")
                .content("{\"name\": \"Audit %s\", \"comment\": \"New team\"}".formatted(suffix)), adminToken)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        rename(id, "Audited " + suffix).andExpect(status().isOk());
        rename(id, "Audited " + suffix).andExpect(status().isOk());
        setActive(id, false).andExpect(status().isOk());
        setActive(id, false).andExpect(status().isOk());
        setActive(id, true).andExpect(status().isOk());

        perform(get("/api/v1/admin/categories/{id}/history", id), adminToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].action")
                        .value(Matchers.contains("CREATED", "RENAMED", "DEACTIVATED", "REACTIVATED")))
                .andExpect(jsonPath("$[0].toValue").value("Audit " + suffix))
                .andExpect(jsonPath("$[0].comment").value("New team"))
                .andExpect(jsonPath("$[1].fromValue").value("Audit " + suffix))
                .andExpect(jsonPath("$[1].toValue").value("Audited " + suffix))
                .andExpect(jsonPath("$[2].fromValue").value("ACTIVE"))
                .andExpect(jsonPath("$[*].changedBy.id", Matchers.everyItem(Matchers.is(adminId))));

        perform(get("/api/v1/admin/categories/{id}/history", 999_999), adminToken).andExpect(status().isNotFound());
        perform(get("/api/v1/admin/categories/{id}/history", id), registerAndLogin())
                .andExpect(status().isForbidden());
    }

    @Test
    void namesAreValidated() throws Exception {
        create("   ", adminToken).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("name"));
        create("x", adminToken).andExpect(status().isBadRequest());
        create("y".repeat(101), adminToken).andExpect(status().isBadRequest());
    }

    @Test
    void onlyAdministratorsCanCreateCategories() throws Exception {
        create("Customer Category", registerAndLogin()).andExpect(status().isForbidden());
        create("Anonymous Category", null).andExpect(status().isUnauthorized());
    }

    private int createId(String name) throws Exception {
        return JsonPath.read(create(name, adminToken).andExpect(status().isCreated()).andReturn().getResponse()
                .getContentAsString(), "$.id");
    }

    private ResultActions rename(int id, String name) throws Exception {
        return perform(patch("/api/v1/categories/{id}", id).content("{\"name\": \"%s\"}".formatted(name)),
                adminToken);
    }

    private ResultActions setActive(int id, boolean active) throws Exception {
        return perform(patch("/api/v1/categories/{id}/active", id).content("{\"active\": %s}".formatted(active)),
                adminToken);
    }

    private static String requestBody(int categoryId) {
        return """
                {"title": "Category check", "description": "Request used to check category behaviour.",
                 "categoryId": %d, "priority": "LOW"}""".formatted(categoryId);
    }

    private String createRequest(String customer, int categoryId) throws Exception {
        return JsonPath.read(perform(post("/api/v1/requests").content(requestBody(categoryId)), customer)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    private ResultActions create(String name, String token) throws Exception {
        return perform(post("/api/v1/categories").content("{\"name\": \"%s\"}".formatted(name)), token);
    }

    private ResultActions perform(MockHttpServletRequestBuilder request, String accessToken) throws Exception {
        request.contentType(MediaType.APPLICATION_JSON);
        if (accessToken != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
        }
        return mvc.perform(request);
    }

    private String login(String email, String password) throws Exception {
        String body = perform(post("/api/v1/auth/login")
                .content("{\"email\": \"%s\", \"password\": \"%s\"}".formatted(email, password)), null)
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.accessToken");
    }

    private String registerAndLogin() throws Exception {
        String email = "cat-" + UUID.randomUUID() + "@example.com";
        perform(post("/api/v1/auth/register").content("""
                {"email": "%s", "password": "Passw0rd123", "fullName": "Category Tester"}""".formatted(email)), null)
                .andExpect(status().isCreated());
        return login(email, "Passw0rd123");
    }
}
