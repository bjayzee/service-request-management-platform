package com.koonage.servicerequests.request;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.ActiveProfiles;

import com.koonage.servicerequests.category.Category;
import com.koonage.servicerequests.category.CategoryRepository;
import com.koonage.servicerequests.support.PostgresTestcontainersConfiguration;
import com.koonage.servicerequests.user.Role;
import com.koonage.servicerequests.user.User;
import com.koonage.servicerequests.user.UserRepository;

import jakarta.persistence.PersistenceException;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(PostgresTestcontainersConfiguration.class)
@ActiveProfiles("test")
class ServiceRequestRepositoryTest {

    private static final PageRequest PAGE = PageRequest.of(0, 50, Sort.by(Sort.Direction.DESC, "createdAt"));

    @Autowired
    ServiceRequestRepository requests;
    @Autowired
    UserRepository users;
    @Autowired
    CategoryRepository categories;
    @Autowired
    TestEntityManager em;

    User alice;
    User bob;
    User admin;
    Category hardware;
    Category network;

    @BeforeEach
    void setUp() {
        alice = users.save(new User(unique("alice"), "hash", "Alice", Role.CUSTOMER));
        bob = users.save(new User(unique("bob"), "hash", "Bob", Role.CUSTOMER));
        admin = users.save(new User(unique("admin"), "hash", "Admin", Role.ADMIN));
        hardware = categories.findAll().stream().filter(c -> c.getName().equals("Hardware")).findFirst().orElseThrow();
        network = categories.findAll().stream().filter(c -> c.getName().startsWith("Network")).findFirst()
                .orElseThrow();
    }

    @Test
    void flywaySeedsReferenceCategories() {
        assertThat(categories.findByActiveTrueOrderByNameAsc()).extracting(Category::getName)
                .contains("Hardware", "Software", "Network & Connectivity");
    }

    @Test
    void ownershipScopedLookupsNeverReturnAnotherCustomersRequest() {
        ServiceRequest alicesRequest = save("Printer jammed", "The office printer jams on every page.", hardware,
                Priority.LOW, alice);

        assertThat(requests.findByIdAndCustomerId(alicesRequest.getId(), alice.getId())).isPresent();
        assertThat(requests.findByIdAndCustomerId(alicesRequest.getId(), bob.getId())).isEmpty();
        assertThat(requests.existsByIdAndCustomerId(alicesRequest.getId(), bob.getId())).isFalse();
    }

    @Test
    void customerSearchIsAlwaysRestrictedToOwnRequestsWhateverTheFilters() {
        ServiceRequest alices = save("Printer jammed", "The office printer jams on every page.", hardware,
                Priority.HIGH, alice);
        assign(alices);
        save("Printer offline", "The second floor printer is offline.", hardware, Priority.HIGH, bob);

        var criteria = new RequestSearchCriteria(null, hardware.getId(), Priority.HIGH, null, "printer", null, null);
        assertThat(requests.searchOwnedBy(bob.getId(), criteria, PAGE)).extracting(r -> r.getCustomer().getId())
                .containsOnly(bob.getId());

        var byAssignee = new RequestSearchCriteria(null, null, null, admin.getId(), null, null, null);
        assertThat(requests.searchOwnedBy(bob.getId(), byAssignee, PAGE)).isEmpty();
        assertThat(requests.searchAll(byAssignee, PAGE)).extracting(ServiceRequest::getId)
                .containsExactly(alices.getId());
    }

    @Test
    void filtersCombineWithAnd() {
        ServiceRequest highHardware = save("Laptop broken screen", "The laptop screen flickers badly.", hardware,
                Priority.HIGH, alice);
        save("Laptop slow", "The laptop has become very slow.", hardware, Priority.LOW, alice);
        save("VPN drops", "The VPN connection drops every hour.", network, Priority.HIGH, alice);

        var criteria = new RequestSearchCriteria(RequestStatus.OPEN, hardware.getId(), Priority.HIGH, null, null,
                null, null);
        assertThat(requests.searchOwnedBy(alice.getId(), criteria, PAGE)).extracting(ServiceRequest::getId)
                .containsExactly(highHardware.getId());
    }

    @Test
    void keywordSearchUsesFullTextMatchingWithStemming() {
        ServiceRequest printer = save("Printer jammed", "Paper keeps jamming in the tray.", hardware, Priority.LOW,
                alice);
        save("Email bounce", "Outgoing emails bounce back.", network, Priority.LOW, alice);

        assertThat(search("printers")).containsExactly(printer.getId());
        assertThat(search("jams tray")).containsExactly(printer.getId());
        assertThat(search("keyboard")).isEmpty();
    }

    @Test
    void keywordSearchCanUseTheGinIndex() {
        em.getEntityManager().createNativeQuery("SET LOCAL enable_seqscan = off").executeUpdate();
        @SuppressWarnings("unchecked")
        List<String> plan = em.getEntityManager().createNativeQuery(
                "EXPLAIN SELECT id FROM service_requests WHERE sr_search_matches(title, description, 'printer')")
                .getResultList();
        assertThat(String.join("\n", plan)).contains("idx_sr_fulltext");
    }

    @Test
    void createdDateRangeIsInclusiveOfFromAndExclusiveOfTo() {
        ServiceRequest early = save("Old request", "Created at the start of December.", hardware, Priority.LOW,
                alice);
        ServiceRequest late = save("New request", "Created in the middle of December.", hardware, Priority.LOW,
                alice);
        setCreatedAt(early, "2026-12-01T00:00:00Z");
        setCreatedAt(late, "2026-12-17T23:59:59Z");

        var december = new RequestSearchCriteria(null, null, null, null, null,
                Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2026-12-18T00:00:00Z"));
        assertThat(requests.searchOwnedBy(alice.getId(), december, PAGE)).hasSize(2);
        var firstHalf = new RequestSearchCriteria(null, null, null, null, null,
                Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2026-12-17T00:00:00Z"));
        assertThat(requests.searchOwnedBy(alice.getId(), firstHalf, PAGE)).extracting(ServiceRequest::getId)
                .containsExactly(early.getId());
    }

    @Test
    void databaseRejectsUppercaseEmails() {
        assertThatThrownBy(() -> em.getEntityManager().createNativeQuery("""
                INSERT INTO users (id, email, password_hash, full_name, role, active, created_at, updated_at)
                VALUES (gen_random_uuid(), 'Upper@Example.com', 'x', 'X', 'CUSTOMER', true, now(), now())""")
                .executeUpdate()).isInstanceOf(PersistenceException.class);
    }

    @Test
    void databaseEnforcesCaseInsensitiveCategoryNames() {
        assertThatThrownBy(() -> em.getEntityManager()
                .createNativeQuery("INSERT INTO categories (name) VALUES ('HARDWARE')").executeUpdate())
                .isInstanceOf(PersistenceException.class);
    }

    @Test
    void databaseRejectsUnknownStatusValues() {
        ServiceRequest request = save("Printer jammed", "The office printer jams on every page.", hardware,
                Priority.LOW, alice);
        assertThatThrownBy(() -> em.getEntityManager()
                .createNativeQuery("UPDATE service_requests SET status = 'REOPENED' WHERE id = :id")
                .setParameter("id", request.getId()).executeUpdate()).isInstanceOf(PersistenceException.class);
    }

    @Test
    void databaseRejectsWorkingStatusWithoutAssignee() {
        ServiceRequest request = save("Printer jammed", "The office printer jams on every page.", hardware,
                Priority.LOW, alice);
        assertThatThrownBy(() -> em.getEntityManager()
                .createNativeQuery("UPDATE service_requests SET status = 'IN_PROGRESS' WHERE id = :id")
                .setParameter("id", request.getId()).executeUpdate()).isInstanceOf(PersistenceException.class);
    }

    @Test
    void categoryHistoryIsAppendOnlyInTheDatabase() {
        em.getEntityManager().createNativeQuery("""
                INSERT INTO category_history (category_id, action, to_value, changed_by, changed_at)
                VALUES (:category, 'CREATED', 'Hardware', :user, now())""")
                .setParameter("category", hardware.getId()).setParameter("user", admin.getId()).executeUpdate();
        assertThatThrownBy(() -> em.getEntityManager()
                .createNativeQuery("DELETE FROM category_history WHERE category_id = :id")
                .setParameter("id", hardware.getId()).executeUpdate())
                .isInstanceOf(PersistenceException.class)
                .hasStackTraceContaining("append-only");
    }

    @Test
    void historyRowsAreAppendOnlyInTheDatabase() {
        ServiceRequest request = save("Printer jammed", "The office printer jams on every page.", hardware,
                Priority.LOW, alice);
        em.getEntityManager().createNativeQuery("""
                INSERT INTO request_status_history (request_id, from_status, to_status, changed_by, changed_at)
                VALUES (:request, NULL, 'OPEN', :user, now())""")
                .setParameter("request", request.getId()).setParameter("user", alice.getId()).executeUpdate();

        assertThatThrownBy(() -> em.getEntityManager()
                .createNativeQuery("UPDATE request_status_history SET to_status = 'CLOSED' WHERE request_id = :id")
                .setParameter("id", request.getId()).executeUpdate())
                .isInstanceOf(PersistenceException.class)
                .hasStackTraceContaining("append-only");
    }

    private ServiceRequest save(String title, String description, Category category, Priority priority,
            User customer) {
        return requests.saveAndFlush(new ServiceRequest(title, description, category, priority, customer));
    }

    private void assign(ServiceRequest request) {
        request.assignTo(admin);
        request.changeStatus(RequestStatus.ASSIGNED, Instant.now());
        requests.saveAndFlush(request);
    }

    private void setCreatedAt(ServiceRequest request, String instant) {
        em.getEntityManager().createNativeQuery("UPDATE service_requests SET created_at = :at WHERE id = :id")
                .setParameter("at", Instant.parse(instant)).setParameter("id", request.getId()).executeUpdate();
        em.clear();
    }

    private List<UUID> search(String keywords) {
        var criteria = new RequestSearchCriteria(null, null, null, null, keywords, null, null);
        return requests.searchOwnedBy(alice.getId(), criteria, PAGE).map(ServiceRequest::getId).getContent();
    }

    private static String unique(String name) {
        return name + "-" + UUID.randomUUID() + "@example.com";
    }
}
