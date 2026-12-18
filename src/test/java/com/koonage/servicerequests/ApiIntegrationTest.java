package com.koonage.servicerequests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.crypto.spec.SecretKeySpec;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

import com.jayway.jsonpath.JsonPath;
import com.koonage.servicerequests.request.RequestStatus;
import com.koonage.servicerequests.request.ServiceRequestRepository;
import com.koonage.servicerequests.support.PostgresTestcontainersConfiguration;
import com.koonage.servicerequests.user.Role;
import com.koonage.servicerequests.user.User;
import com.koonage.servicerequests.user.UserRepository;

/**
 * End-to-end API behaviour against PostgreSQL (Testcontainers), through the real security filter chain.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainersConfiguration.class)
@ActiveProfiles("test")
class ApiIntegrationTest {

    private static final String ADMIN_EMAIL = "admin@koonage.test";
    private static final String ADMIN_PASSWORD = "AdminPassw0rd";
    private static final String PASSWORD = "Passw0rd123";

    @Autowired
    MockMvc mvc;
    @Autowired
    UserRepository users;
    @Autowired
    ServiceRequestRepository requests;
    @Autowired
    PasswordEncoder passwordEncoder;
    @Autowired
    JwtEncoder jwtEncoder;
    @Autowired
    TransactionTemplate transactions;

    String adminToken;
    String adminId;

    @BeforeEach
    void logInAdministrator() throws Exception {
        adminToken = login(ADMIN_EMAIL, ADMIN_PASSWORD).accessToken();
        adminId = read(perform(get("/api/v1/users/me"), adminToken).andExpect(status().isOk()), "$.id");
    }

    // ---------------------------------------------------------------- core lifecycle

    @Test
    void customerRequestGoesThroughTheFullLifecycleWithCompleteAuditTrail() throws Exception {
        String email = uniqueEmail();
        perform(post("/api/v1/auth/register").content("""
                {"email": "%s", "password": "%s", "fullName": "Jane Doe", "role": "ADMIN"}"""
                .formatted(email.toUpperCase(), PASSWORD)), null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.password").doesNotExist());
        String customer = login(email, PASSWORD).accessToken();
        perform(get("/api/v1/users/me"), customer).andExpect(jsonPath("$.role").value("CUSTOMER"));

        String id = createRequest(customer, "Router not connecting");
        perform(get("/api/v1/requests/{id}", id), customer)
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.assignee").doesNotExist());

        perform(get("/api/v1/admin/users").param("role", "ADMIN").param("active", "true").param("size", "100"),
                adminToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id", Matchers.hasItem(adminId)))
                .andExpect(jsonPath("$.content[*].role", Matchers.everyItem(Matchers.is("ADMIN"))));

        assign(id, adminId).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ASSIGNED"))
                .andExpect(jsonPath("$.assignee.id").value(adminId));

        changeStatus(id, "IN_PROGRESS").andExpect(status().isOk());
        changeStatus(id, "ON_HOLD").andExpect(status().isOk());
        changeStatus(id, "IN_PROGRESS").andExpect(status().isOk());
        changeStatus(id, "RESOLVED").andExpect(jsonPath("$.resolvedAt").isNotEmpty());
        changeStatus(id, "IN_PROGRESS").andExpect(jsonPath("$.resolvedAt").doesNotExist());
        changeStatus(id, "RESOLVED").andExpect(status().isOk());
        changeStatus(id, "CLOSED").andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.resolvedAt").isNotEmpty());

        perform(get("/api/v1/requests/{id}/history", id), customer)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].toStatus").value(Matchers.contains("OPEN", "ASSIGNED", "IN_PROGRESS",
                        "ON_HOLD", "IN_PROGRESS", "RESOLVED", "IN_PROGRESS", "RESOLVED", "CLOSED")))
                .andExpect(jsonPath("$[0].fromStatus").doesNotExist())
                .andExpect(jsonPath("$[1].fromStatus").value("OPEN"))
                .andExpect(jsonPath("$[1].changedBy.id").value(adminId))
                .andExpect(jsonPath("$[1].comment").value("assigning"));
        perform(get("/api/v1/requests/{id}/assignment-history", id), customer)
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].previousAssignee").doesNotExist())
                .andExpect(jsonPath("$[0].newAssignee.id").value(adminId))
                .andExpect(jsonPath("$[0].assignedBy.id").value(adminId));

        for (String next : List.of("OPEN", "IN_PROGRESS", "RESOLVED", "CANCELLED")) {
            changeStatus(id, next).andExpect(status().isConflict());
        }
        assign(id, adminId).andExpect(status().isConflict());
    }

    @Test
    void reassignmentChangesAssigneeKeepsStatusAndIsAudited() throws Exception {
        String customer = registerAndLogin();
        String id = createRequest(customer, "Laptop will not boot");
        String secondAdmin = createUser(Role.ADMIN, true).getId().toString();

        assign(id, adminId).andExpect(status().isOk());
        changeStatus(id, "IN_PROGRESS").andExpect(status().isOk());
        assign(id, secondAdmin)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.assignee.id").value(secondAdmin));

        perform(get("/api/v1/requests/{id}/assignment-history", id), adminToken)
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[1].previousAssignee.id").value(adminId))
                .andExpect(jsonPath("$[1].newAssignee.id").value(secondAdmin));
        perform(get("/api/v1/requests/{id}/history", id), adminToken)
                .andExpect(jsonPath("$[*].toStatus").value(Matchers.contains("OPEN", "ASSIGNED", "IN_PROGRESS")));

        assign(id, secondAdmin).andExpect(status().isConflict());
    }

    @Test
    void onlyActiveAdministratorsCanBeAssigned() throws Exception {
        String customer = registerAndLogin();
        String id = createRequest(customer, "Monitor flickering");
        String customerId = read(perform(get("/api/v1/users/me"), customer), "$.id");
        String inactiveAdmin = createUser(Role.ADMIN, false).getId().toString();

        assign(id, customerId).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("assigneeId"));
        assign(id, inactiveAdmin).andExpect(status().isBadRequest());
        assign(id, UUID.randomUUID().toString()).andExpect(status().isBadRequest());

        perform(get("/api/v1/requests/{id}", id), adminToken).andExpect(jsonPath("$.status").value("OPEN"));
        perform(get("/api/v1/requests/{id}/assignment-history", id), adminToken)
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void forbiddenTransitionsReturn409AndLeaveNoHistory() throws Exception {
        String customer = registerAndLogin();
        String id = createRequest(customer, "Keyboard missing keys");

        changeStatus(id, "IN_PROGRESS").andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(Matchers.containsString("OPEN to IN_PROGRESS")));
        changeStatus(id, "ASSIGNED").andExpect(status().isConflict());
        changeStatus(id, "RESOLVED").andExpect(status().isConflict());
        changeStatus(id, "CANCELLED").andExpect(status().isOk());
        changeStatus(id, "OPEN").andExpect(status().isConflict());

        perform(get("/api/v1/requests/{id}/history", id), customer)
                .andExpect(jsonPath("$[*].toStatus").value(Matchers.contains("OPEN", "CANCELLED")));
    }

    // ---------------------------------------------------------------- authorization boundaries

    @Test
    void customersCannotSeeOtherCustomersRequests() throws Exception {
        String alice = registerAndLogin();
        String bob = registerAndLogin();
        String alicesRequest = createRequest(alice, "Alice's printer is broken");
        createRequest(bob, "Bob's printer is broken");

        perform(get("/api/v1/requests/{id}", alicesRequest), bob).andExpect(status().isNotFound());
        perform(get("/api/v1/requests/{id}/history", alicesRequest), bob).andExpect(status().isNotFound());
        perform(get("/api/v1/requests/{id}/assignment-history", alicesRequest), bob)
                .andExpect(status().isNotFound());
        perform(get("/api/v1/requests/{id}", UUID.randomUUID()), bob).andExpect(status().isNotFound());

        perform(get("/api/v1/requests").param("q", "printer"), bob)
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].title").value("Bob's printer is broken"));
        perform(get("/api/v1/requests/{id}", alicesRequest), adminToken).andExpect(status().isOk());
    }

    @Test
    void customersCannotCallAdministratorOperations() throws Exception {
        String customer = registerAndLogin();
        String id = createRequest(customer, "Need software licence");

        perform(get("/api/v1/admin/dashboard"), customer).andExpect(status().isForbidden());
        perform(get("/api/v1/admin/users"), customer).andExpect(status().isForbidden());
        perform(patch("/api/v1/requests/{id}/status", id).content("{\"status\": \"CANCELLED\"}"), customer)
                .andExpect(status().isForbidden());
        perform(patch("/api/v1/requests/{id}/assignment", id).content("{\"assigneeId\": \"" + adminId + "\"}"),
                customer).andExpect(status().isForbidden());
        perform(get("/actuator/metrics"), customer).andExpect(status().isForbidden());

        perform(get("/api/v1/requests/{id}", id), customer).andExpect(jsonPath("$.status").value("OPEN"));
    }

    @Test
    void invalidExpiredAndForeignTokensAreRejected() throws Exception {
        perform(get("/api/v1/requests"), null).andExpect(status().isUnauthorized());
        perform(get("/api/v1/requests"), "garbage").andExpect(status().isUnauthorized());

        UUID adminUuid = UUID.fromString(adminId);
        String expired = token(jwtEncoder, adminUuid, Instant.now().minusSeconds(3600),
                Instant.now().minusSeconds(600), "koonage-srmp");
        perform(get("/api/v1/requests"), expired).andExpect(status().isUnauthorized());

        String wrongIssuer = token(jwtEncoder, adminUuid, Instant.now(), Instant.now().plusSeconds(600), "evil");
        perform(get("/api/v1/requests"), wrongIssuer).andExpect(status().isUnauthorized());

        JwtEncoder foreignKey = NimbusJwtEncoder.withSecretKey(new SecretKeySpec(
                "another-key-that-is-at-least-32-bytes-long!!".getBytes(StandardCharsets.UTF_8), "HmacSHA256"))
                .algorithm(MacAlgorithm.HS256).build();
        String forged = token(foreignKey, adminUuid, Instant.now(), Instant.now().plusSeconds(600), "koonage-srmp");
        perform(get("/api/v1/requests"), forged).andExpect(status().isUnauthorized());
    }

    @Test
    void deactivatedUsersAreLockedOutImmediately() throws Exception {
        String email = uniqueEmail();
        register(email);
        Tokens tokens = login(email, PASSWORD);
        perform(get("/api/v1/users/me"), tokens.accessToken()).andExpect(status().isOk());

        transactions.executeWithoutResult(tx -> users.findByEmail(email).orElseThrow().deactivate());

        perform(get("/api/v1/users/me"), tokens.accessToken()).andExpect(status().isUnauthorized());
        refresh(tokens.refreshToken()).andExpect(status().isUnauthorized());
        perform(post("/api/v1/auth/login").content(credentials(email, PASSWORD)), null)
                .andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- tokens and login protection

    @Test
    void refreshTokensRotateAndReuseRevokesTheWholeSession() throws Exception {
        String email = uniqueEmail();
        register(email);
        Tokens first = login(email, PASSWORD);

        String body = refresh(first.refreshToken()).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString();
        Tokens second = new Tokens(JsonPath.read(body, "$.accessToken"), JsonPath.read(body, "$.refreshToken"));
        assertThat(second.refreshToken()).isNotEqualTo(first.refreshToken());
        perform(get("/api/v1/users/me"), second.accessToken()).andExpect(status().isOk());

        refresh(first.refreshToken()).andExpect(status().isUnauthorized());
        refresh(second.refreshToken()).andExpect(status().isUnauthorized());

        Tokens other = login(email, PASSWORD);
        refresh(other.refreshToken()).andExpect(status().isOk());
    }

    @Test
    void logoutRevokesTheSession() throws Exception {
        String email = uniqueEmail();
        register(email);
        Tokens tokens = login(email, PASSWORD);

        perform(post("/api/v1/auth/logout").content(refreshBody(tokens.refreshToken())), tokens.accessToken())
                .andExpect(status().isNoContent());
        refresh(tokens.refreshToken()).andExpect(status().isUnauthorized());
        perform(post("/api/v1/auth/logout").content(refreshBody(tokens.refreshToken())), null)
                .andExpect(status().isUnauthorized());
    }

    @Test
    void repeatedFailedLoginsAreRateLimited() throws Exception {
        String email = uniqueEmail();
        register(email);
        for (int attempt = 0; attempt < 5; attempt++) {
            perform(post("/api/v1/auth/login").content(credentials(email, "WrongPassw0rd")), null)
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.detail").value("Invalid e-mail or password."));
        }
        perform(post("/api/v1/auth/login").content(credentials(email, PASSWORD)), null)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER));
    }

    @Test
    void unknownAccountsGetTheSameResponseAsWrongPasswords() throws Exception {
        perform(post("/api/v1/auth/login").content(credentials(uniqueEmail(), PASSWORD)), null)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Invalid e-mail or password."));
    }

    @Test
    void registrationValidatesInputAndRejectsDuplicates() throws Exception {
        String email = uniqueEmail();
        register(email);
        perform(post("/api/v1/auth/register").content("""
                {"email": "%s", "password": "%s", "fullName": "Again"}""".formatted(email, PASSWORD)), null)
                .andExpect(status().isConflict());
        perform(post("/api/v1/auth/register").content("""
                {"email": "not-an-email", "password": "lettersonly", "fullName": ""}"""), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field",
                        Matchers.containsInAnyOrder("email", "password", "fullName")));
    }

    // ---------------------------------------------------------------- dashboard, concurrency, documentation

    @Test
    void dashboardTotalsReconcileWithRequestRecords() throws Exception {
        String customer = registerAndLogin();
        String toCancel = createRequest(customer, "Cancel me please");
        changeStatus(toCancel, "CANCELLED").andExpect(status().isOk());
        String toResolve = createRequest(customer, "Resolve me please");
        assign(toResolve, adminId);
        changeStatus(toResolve, "IN_PROGRESS");
        changeStatus(toResolve, "RESOLVED").andExpect(status().isOk());
        createRequest(customer, "Leave me open");

        String body = perform(get("/api/v1/admin/dashboard"), adminToken).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString();
        long total = ((Number) JsonPath.read(body, "$.totalRequests")).longValue();
        Map<String, Number> byStatus = JsonPath.read(body, "$.countsByStatus");
        long pending = ((Number) JsonPath.read(body, "$.pendingTotal")).longValue();
        long resolved = ((Number) JsonPath.read(body, "$.resolvedTotal")).longValue();
        long cancelled = ((Number) JsonPath.read(body, "$.cancelledTotal")).longValue();

        assertThat(total).isEqualTo(requests.count());
        assertThat(byStatus.keySet()).containsExactlyInAnyOrder(
                java.util.Arrays.stream(RequestStatus.values()).map(Enum::name).toArray(String[]::new));
        assertThat(byStatus.values().stream().mapToLong(Number::longValue).sum()).isEqualTo(total);
        assertThat(pending + resolved + cancelled).isEqualTo(total);
        assertThat(pending).isEqualTo(byStatus.get("OPEN").longValue() + byStatus.get("ASSIGNED").longValue()
                + byStatus.get("IN_PROGRESS").longValue() + byStatus.get("ON_HOLD").longValue());
        assertThat(resolved).isEqualTo(byStatus.get("RESOLVED").longValue() + byStatus.get("CLOSED").longValue());
        assertThat(cancelled).isEqualTo(byStatus.get("CANCELLED").longValue());
        assertThat(resolved).isPositive();
        assertThat(cancelled).isPositive();
    }

    @Test
    void staleExpectedVersionIsRejectedWith409() throws Exception {
        String customer = registerAndLogin();
        String id = createRequest(customer, "Phone line crackles");
        assign(id, adminId).andExpect(jsonPath("$.version").value(1));

        perform(patch("/api/v1/requests/{id}/status", id)
                .content("{\"status\": \"IN_PROGRESS\", \"expectedVersion\": 0}"), adminToken)
                .andExpect(status().isConflict());
        perform(patch("/api/v1/requests/{id}/status", id)
                .content("{\"status\": \"IN_PROGRESS\", \"expectedVersion\": 1}"), adminToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(2));
    }

    @Test
    void concurrentModificationsDoNotSilentlyOverwriteEachOther() throws Exception {
        String customer = registerAndLogin();
        UUID id = UUID.fromString(createRequest(customer, "Concurrent update target"));
        User admin = users.findById(UUID.fromString(adminId)).orElseThrow();

        // Two administrators load the same version; the first commits, the second must fail.
        var staleCopy = transactions.execute(tx -> requests.findById(id).orElseThrow());
        transactions.executeWithoutResult(tx -> {
            var fresh = requests.findById(id).orElseThrow();
            fresh.assignTo(admin);
            fresh.changeStatus(RequestStatus.ASSIGNED, Instant.now());
        });
        staleCopy.changeStatus(RequestStatus.CANCELLED, Instant.now());
        assertThatThrownBy(() -> transactions.executeWithoutResult(tx -> requests.save(staleCopy)))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);

        perform(get("/api/v1/requests/{id}", id), adminToken).andExpect(jsonPath("$.status").value("ASSIGNED"));
    }

    @Test
    void listSupportsFilteringSortingAndPagination() throws Exception {
        String customer = registerAndLogin();
        createRequest(customer, "Alpha request title");
        createRequest(customer, "Bravo request title");
        createRequest(customer, "Charlie request title");

        perform(get("/api/v1/requests").param("sort", "title,asc").param("size", "2"), customer)
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content[*].title")
                        .value(Matchers.contains("Alpha request title", "Bravo request title")));
        perform(get("/api/v1/requests").param("sort", "title,asc").param("size", "2").param("page", "1"), customer)
                .andExpect(jsonPath("$.content[*].title").value(Matchers.contains("Charlie request title")));
        perform(get("/api/v1/requests").param("sort", "passwordHash,asc"), customer)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("sort"));
        perform(get("/api/v1/requests").param("status", "CLOSED"), customer)
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void openApiDocumentAndHealthAreAvailable() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/requests'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/requests/{id}/status'].patch.responses['409']").exists())
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
                .andExpect(jsonPath("$.components.schemas.Problem").exists());
        mvc.perform(get("/actuator/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
    }

    // ---------------------------------------------------------------- helpers

    record Tokens(String accessToken, String refreshToken) {
    }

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
        return "user-" + UUID.randomUUID() + "@example.com";
    }

    private static String credentials(String email, String password) {
        return "{\"email\": \"%s\", \"password\": \"%s\"}".formatted(email, password);
    }

    private static String refreshBody(String refreshToken) {
        return "{\"refreshToken\": \"%s\"}".formatted(refreshToken);
    }

    private void register(String email) throws Exception {
        perform(post("/api/v1/auth/register").content("""
                {"email": "%s", "password": "%s", "fullName": "Test Customer"}""".formatted(email, PASSWORD)), null)
                .andExpect(status().isCreated());
    }

    private Tokens login(String email, String password) throws Exception {
        String body = perform(post("/api/v1/auth/login").content(credentials(email, password)), null)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return new Tokens(JsonPath.read(body, "$.accessToken"), JsonPath.read(body, "$.refreshToken"));
    }

    private String registerAndLogin() throws Exception {
        String email = uniqueEmail();
        register(email);
        return login(email, PASSWORD).accessToken();
    }

    private ResultActions refresh(String refreshToken) throws Exception {
        return perform(post("/api/v1/auth/refresh").content(refreshBody(refreshToken)), null);
    }

    private User createUser(Role role, boolean active) {
        return transactions.execute(tx -> {
            User user = new User(uniqueEmail(), passwordEncoder.encode(PASSWORD), role + " user", role);
            if (!active) {
                user.deactivate();
            }
            return users.save(user);
        });
    }

    private String createRequest(String customerToken, String title) throws Exception {
        return read(perform(post("/api/v1/requests").content("""
                {"title": "%s", "description": "Detailed description of the problem.", "categoryId": 3,
                 "priority": "MEDIUM"}""".formatted(title)), customerToken).andExpect(status().isCreated()), "$.id");
    }

    private ResultActions assign(String requestId, String assigneeId) throws Exception {
        return perform(patch("/api/v1/requests/{id}/assignment", requestId).content("""
                {"assigneeId": "%s", "comment": "assigning"}""".formatted(assigneeId)), adminToken);
    }

    private ResultActions changeStatus(String requestId, String status) throws Exception {
        return perform(patch("/api/v1/requests/{id}/status", requestId)
                .content("{\"status\": \"%s\", \"comment\": \"to %s\"}".formatted(status, status)), adminToken);
    }

    private static String token(JwtEncoder encoder, UUID subject, Instant issuedAt, Instant expiresAt,
            String issuer) {
        JwtClaimsSet claims = JwtClaimsSet.builder().issuer(issuer).subject(subject.toString()).issuedAt(issuedAt)
                .expiresAt(expiresAt).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).type("JWT").build(),
                claims)).getTokenValue();
    }
}
