package com.koonage.servicerequests;

import static org.assertj.core.api.Assertions.assertThat;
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

/** Administrator onboarding (invitations) and account administration, end to end. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainersConfiguration.class)
@ActiveProfiles("test")
class AdminOnboardingIntegrationTest {

    private static final String PASSWORD = "Passw0rd123";

    @Autowired
    MockMvc mvc;

    String adminToken;
    String adminId;

    @BeforeEach
    void logInAdministrator() throws Exception {
        adminToken = login("admin@koonage.test", "AdminPassw0rd")[0];
        adminId = read(perform(get("/api/v1/users/me"), adminToken), "$.id");
    }

    @Test
    void invitedAdministratorAcceptsLogsInAndCanAdminister() throws Exception {
        String email = uniqueEmail();
        String body = perform(post("/api/v1/admin/invitations").content("{\"email\": \"%s\"}".formatted(email)),
                adminToken)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.invitation.status").value("PENDING"))
                .andExpect(jsonPath("$.invitation.invitedBy.id").value(adminId))
                .andExpect(jsonPath("$.invitationToken").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        String token = JsonPath.read(body, "$.invitationToken");
        String invitationId = JsonPath.read(body, "$.invitation.id");

        String newAdminId = read(accept(token, "Alex Admin").andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("ADMIN"))
                .andExpect(jsonPath("$.email").value(email)), "$.id");

        String newAdmin = login(email, PASSWORD)[0];
        perform(get("/api/v1/admin/dashboard"), newAdmin).andExpect(status().isOk());
        perform(get("/api/v1/admin/users").param("role", "ADMIN").param("active", "true").param("size", "100"),
                adminToken).andExpect(jsonPath("$.content[*].id", Matchers.hasItem(newAdminId)));

        accept(token, "Someone Else").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("invitationToken"));
        perform(get("/api/v1/admin/invitations").param("status", "ACCEPTED").param("size", "100"), adminToken)
                .andExpect(jsonPath("$.content[*].id", Matchers.hasItem(invitationId)))
                .andExpect(jsonPath("$.content[*].invitationToken").doesNotExist());
        perform(get("/api/v1/admin/users/{id}/history", newAdminId), adminToken)
                .andExpect(jsonPath("$[0].action").value("CREATED_BY_INVITATION"))
                .andExpect(jsonPath("$[0].changedBy.id").value(adminId));
    }

    @Test
    void revokedAndReplacedInvitationsCannotBeAccepted() throws Exception {
        String email = uniqueEmail();
        String first = invite(email);
        String second = invite(email);

        accept(first, "Old Token").andExpect(status().isBadRequest());

        java.util.List<String> pendingIds = JsonPath.read(perform(get("/api/v1/admin/invitations")
                .param("status", "PENDING").param("size", "100"), adminToken).andReturn().getResponse()
                .getContentAsString(), "$.content[?(@.email == '" + email + "')].id");
        assertThat(pendingIds).hasSize(1);
        String secondId = pendingIds.get(0);
        perform(post("/api/v1/admin/invitations/{id}/revoke", secondId), adminToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REVOKED"));
        perform(post("/api/v1/admin/invitations/{id}/revoke", secondId), adminToken)
                .andExpect(status().isConflict());
        accept(second, "Revoked Token").andExpect(status().isBadRequest());
    }

    @Test
    void existingAccountsArePromotedNotInvited() throws Exception {
        String email = uniqueEmail();
        register(email);
        perform(post("/api/v1/admin/invitations").content("{\"email\": \"%s\"}".formatted(email)), adminToken)
                .andExpect(status().isConflict());
    }

    @Test
    void promotionAndDemotionTakeEffectImmediatelyAndAreAudited() throws Exception {
        String email = uniqueEmail();
        String userId = register(email);
        String token = login(email, PASSWORD)[0];
        perform(get("/api/v1/admin/dashboard"), token).andExpect(status().isForbidden());

        changeRole(userId, "ADMIN", adminToken).andExpect(status().isOk()).andExpect(jsonPath("$.role").value("ADMIN"));
        perform(get("/api/v1/admin/dashboard"), token).andExpect(status().isOk());

        changeRole(userId, "CUSTOMER", adminToken).andExpect(status().isOk());
        perform(get("/api/v1/admin/dashboard"), token).andExpect(status().isForbidden());

        perform(get("/api/v1/admin/users/{id}/history", userId), adminToken)
                .andExpect(jsonPath("$[*].action").value(Matchers.contains("ROLE_CHANGED", "ROLE_CHANGED")))
                .andExpect(jsonPath("$[0].fromValue").value("CUSTOMER"))
                .andExpect(jsonPath("$[0].toValue").value("ADMIN"))
                .andExpect(jsonPath("$[1].toValue").value("CUSTOMER"))
                .andExpect(jsonPath("$[0].comment").value("audit check"));
    }

    @Test
    void anAdministratorWithOpenAssignedWorkCannotBeDemoted() throws Exception {
        String adminEmail = uniqueEmail();
        String secondAdminId = register(adminEmail);
        changeRole(secondAdminId, "ADMIN", adminToken).andExpect(status().isOk());

        String customerEmail = uniqueEmail();
        register(customerEmail);
        String customer = login(customerEmail, PASSWORD)[0];
        String requestId = read(perform(post("/api/v1/requests").content("""
                {"title": "Assigned work item", "description": "Something that needs doing.", "categoryId": 1,
                 "priority": "LOW"}"""), customer), "$.id");
        perform(patch("/api/v1/requests/{id}/assignment", requestId)
                .content("{\"assigneeId\": \"%s\"}".formatted(secondAdminId)), adminToken)
                .andExpect(status().isOk());

        changeRole(secondAdminId, "CUSTOMER", adminToken).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(Matchers.containsString("Reassign")));

        perform(patch("/api/v1/requests/{id}/assignment", requestId)
                .content("{\"assigneeId\": \"%s\"}".formatted(adminId)), adminToken).andExpect(status().isOk());
        changeRole(secondAdminId, "CUSTOMER", adminToken).andExpect(status().isOk());
    }

    @Test
    void deactivationLocksTheAccountOutAndReactivationRestoresLogin() throws Exception {
        String email = uniqueEmail();
        String userId = register(email);
        String[] tokens = login(email, PASSWORD);

        changeActive(userId, false).andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        perform(get("/api/v1/users/me"), tokens[0]).andExpect(status().isUnauthorized());
        perform(post("/api/v1/auth/login").content(credentials(email, PASSWORD)), null)
                .andExpect(status().isUnauthorized());

        changeActive(userId, true).andExpect(status().isOk()).andExpect(jsonPath("$.active").value(true));
        // Sessions revoked at deactivation stay revoked; the user must log in again.
        perform(post("/api/v1/auth/refresh").content("{\"refreshToken\": \"%s\"}".formatted(tokens[1])), null)
                .andExpect(status().isUnauthorized());
        assertThat(login(email, PASSWORD)[0]).isNotBlank();

        perform(get("/api/v1/admin/users/{id}/history", userId), adminToken)
                .andExpect(jsonPath("$[*].action").value(Matchers.contains("DEACTIVATED", "REACTIVATED")));
    }

    @Test
    void administratorsCannotChangeTheirOwnAccount() throws Exception {
        changeRole(adminId, "CUSTOMER", adminToken).andExpect(status().isConflict());
        changeActive(adminId, false).andExpect(status().isConflict());
        perform(get("/api/v1/admin/dashboard"), adminToken).andExpect(status().isOk());
    }

    @Test
    void customersCannotInviteOrAdministerAccounts() throws Exception {
        String email = uniqueEmail();
        String userId = register(email);
        String customer = login(email, PASSWORD)[0];

        perform(post("/api/v1/admin/invitations").content("{\"email\": \"%s\"}".formatted(uniqueEmail())), customer)
                .andExpect(status().isForbidden());
        perform(get("/api/v1/admin/invitations"), customer).andExpect(status().isForbidden());
        changeRole(userId, "ADMIN", customer).andExpect(status().isForbidden());
        perform(patch("/api/v1/admin/users/{id}/active", adminId).content("{\"active\": false}"), customer)
                .andExpect(status().isForbidden());
    }

    @Test
    void unknownUsersAndBadInputAreRejected() throws Exception {
        changeRole(UUID.randomUUID().toString(), "ADMIN", adminToken).andExpect(status().isNotFound());
        perform(patch("/api/v1/admin/users/{id}/role", adminId).content("{\"role\": \"SUPERUSER\"}"), adminToken)
                .andExpect(status().isBadRequest());
        accept("not-a-real-token", "X Y").andExpect(status().isBadRequest());
        perform(post("/api/v1/auth/invitations/accept").content("""
                {"invitationToken": "x", "fullName": "X", "password": "weak"}"""), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("password"));
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions perform(MockHttpServletRequestBuilder request, String accessToken) throws Exception {
        request.contentType(MediaType.APPLICATION_JSON);
        if (accessToken != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
        }
        return mvc.perform(request);
    }

    private static String read(ResultActions result, String path) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), path);
    }

    private static String uniqueEmail() {
        return "onboard-" + UUID.randomUUID() + "@example.com";
    }

    private static String credentials(String email, String password) {
        return "{\"email\": \"%s\", \"password\": \"%s\"}".formatted(email, password);
    }

    private String register(String email) throws Exception {
        return read(perform(post("/api/v1/auth/register").content("""
                {"email": "%s", "password": "%s", "fullName": "Onboarding User"}""".formatted(email, PASSWORD)),
                null).andExpect(status().isCreated()), "$.id");
    }

    /** @return access token and refresh token */
    private String[] login(String email, String password) throws Exception {
        String body = perform(post("/api/v1/auth/login").content(credentials(email, password)), null)
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return new String[] {JsonPath.read(body, "$.accessToken"), JsonPath.read(body, "$.refreshToken")};
    }

    private String invite(String email) throws Exception {
        return read(perform(post("/api/v1/admin/invitations").content("{\"email\": \"%s\"}".formatted(email)),
                adminToken).andExpect(status().isCreated()), "$.invitationToken");
    }

    private ResultActions accept(String token, String fullName) throws Exception {
        return perform(post("/api/v1/auth/invitations/accept").content("""
                {"invitationToken": "%s", "fullName": "%s", "password": "%s"}""".formatted(token, fullName, PASSWORD)),
                null);
    }

    private ResultActions changeRole(String userId, String role, String token) throws Exception {
        return perform(patch("/api/v1/admin/users/{id}/role", userId)
                .content("{\"role\": \"%s\", \"comment\": \"audit check\"}".formatted(role)), token);
    }

    private ResultActions changeActive(String userId, boolean active) throws Exception {
        return perform(patch("/api/v1/admin/users/{id}/active", userId)
                .content("{\"active\": %s}".formatted(active)), adminToken);
    }
}
