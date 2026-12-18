package com.koonage.servicerequests.request;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.koonage.servicerequests.category.CategoryResponse;
import com.koonage.servicerequests.common.security.CorsProperties;
import com.koonage.servicerequests.common.security.CurrentUser;
import com.koonage.servicerequests.common.security.JwtConfig;
import com.koonage.servicerequests.common.security.JwtProperties;
import com.koonage.servicerequests.common.security.PrincipalLookup;
import com.koonage.servicerequests.common.security.ProblemSecurityHandler;
import com.koonage.servicerequests.common.security.SecurityConfig;
import com.koonage.servicerequests.request.dto.CreateServiceRequestRequest;
import com.koonage.servicerequests.request.dto.ServiceRequestResponse;
import com.koonage.servicerequests.user.dto.UserSummary;

@WebMvcTest(controllers = ServiceRequestController.class)
@Import({SecurityConfig.class, JwtConfig.class, ProblemSecurityHandler.class,
        ServiceRequestControllerWebTest.Properties.class})
@ActiveProfiles("test")
class ServiceRequestControllerWebTest {

    @TestConfiguration
    @EnableConfigurationProperties({JwtProperties.class, CorsProperties.class})
    static class Properties {
    }

    private static final String VALID_BODY = """
            {"title": "Router not connecting", "description": "Office router drops connection intermittently.",
             "categoryId": "3", "priority": "HIGH"}""";

    @Autowired
    MockMvc mvc;

    @MockitoBean
    ServiceRequestService service;

    @MockitoBean
    PrincipalLookup principalLookup;

    private final UUID userId = UUID.randomUUID();

    private JwtRequestPostProcessor customer() {
        return jwt().jwt(token -> token.subject(userId.toString()))
                .authorities(new SimpleGrantedAuthority(CurrentUser.ROLE_CUSTOMER));
    }

    private JwtRequestPostProcessor admin() {
        return jwt().jwt(token -> token.subject(userId.toString()))
                .authorities(new SimpleGrantedAuthority(CurrentUser.ROLE_ADMIN));
    }

    @Test
    void createReturns201WithLocationAndUsesTheAuthenticatedCustomer() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.create(eq(new CurrentUser(userId, false)), any(CreateServiceRequestRequest.class)))
                .thenReturn(new ServiceRequestResponse(id, "Router not connecting", "Office router drops.",
                        new CategoryResponse(3L, "Network"), Priority.HIGH, RequestStatus.OPEN,
                        new UserSummary(userId, "Jane"), null, 0, Instant.now(), Instant.now(), null));

        mvc.perform(post("/api/v1/requests").with(customer()).contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", Matchers.endsWith("/api/v1/requests/" + id)))
                .andExpect(jsonPath("$.status").value("OPEN"));
    }

    @Test
    void validationFailuresReturnProblemDetailsWithFieldErrors() throws Exception {
        mvc.perform(post("/api/v1/requests").with(customer()).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "   abc   ", "description": "too short", "categoryId": null}"""))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.traceId").isNotEmpty())
                .andExpect(jsonPath("$.instance").value("/api/v1/requests"))
                .andExpect(jsonPath("$.errors[*].field",
                        Matchers.containsInAnyOrder("title", "description", "categoryId", "priority")));
        verifyNoInteractions(service);
    }

    @Test
    void malformedJsonAndUnknownEnumValuesAreBadRequests() throws Exception {
        mvc.perform(post("/api/v1/requests").with(customer()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(Matchers.not(Matchers.containsString("Exception"))));
        mvc.perform(post("/api/v1/requests").with(customer()).contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY.replace("HIGH", "URGENT")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("priority"));
    }

    @Test
    void listRejectsOutOfRangePagination() throws Exception {
        mvc.perform(get("/api/v1/requests").param("size", "101").with(admin()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("size"));
        mvc.perform(get("/api/v1/requests").param("page", "-1").with(admin()))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/requests").param("status", "SOMETHING").with(admin()))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/requests").param("from", "2026-12-17").param("to", "2026-12-01").with(admin()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("from"));
        verifyNoInteractions(service);
    }

    @Test
    void unauthenticatedRequestsGet401ProblemResponses() throws Exception {
        mvc.perform(get("/api/v1/requests"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().exists("WWW-Authenticate"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
        mvc.perform(get("/api/v1/requests").header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void customersCannotAssignOrChangeStatusAndAdminsCannotCreate() throws Exception {
        UUID id = UUID.randomUUID();
        mvc.perform(patch("/api/v1/requests/{id}/status", id).with(customer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\": \"IN_PROGRESS\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
        mvc.perform(patch("/api/v1/requests/{id}/assignment", id).with(customer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"assigneeId\": \"" + userId + "\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/requests").with(admin()).contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isForbidden());
        verify(service, never()).changeStatus(any(), any(), any());
        verify(service, never()).assign(any(), any(), any());
        verify(service, never()).create(any(), any());
    }

    @Test
    void incomingRequestIdIsEchoed() throws Exception {
        mvc.perform(get("/api/v1/requests").header("X-Request-Id", "client-trace-1234"))
                .andExpect(header().string("X-Request-Id", "client-trace-1234"))
                .andExpect(jsonPath("$.traceId").value("client-trace-1234"));
    }
}
