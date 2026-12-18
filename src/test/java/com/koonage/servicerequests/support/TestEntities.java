package com.koonage.servicerequests.support;

import java.util.UUID;

import org.springframework.test.util.ReflectionTestUtils;

import com.koonage.servicerequests.category.Category;
import com.koonage.servicerequests.request.Priority;
import com.koonage.servicerequests.request.ServiceRequest;
import com.koonage.servicerequests.user.Role;
import com.koonage.servicerequests.user.User;

/** In-memory entities with identifiers, for unit tests that do not touch the database. */
public final class TestEntities {

    private TestEntities() {
    }

    public static User user(Role role) {
        User user = new User(UUID.randomUUID() + "@example.com", "hash", role.name().toLowerCase() + " user", role);
        ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
        return user;
    }

    public static Category category() {
        Category category = new Category("Hardware");
        ReflectionTestUtils.setField(category, "id", 1L);
        return category;
    }

    public static ServiceRequest request(User customer) {
        ServiceRequest request = new ServiceRequest("Printer jammed", "The office printer jams on every page.",
                category(), Priority.MEDIUM, customer);
        ReflectionTestUtils.setField(request, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(request, "version", 0L);
        return request;
    }
}
