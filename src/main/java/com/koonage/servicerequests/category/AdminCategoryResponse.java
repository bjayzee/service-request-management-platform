package com.koonage.servicerequests.category;

import java.time.Instant;

/** Administrator view of a category, including inactive ones. */
public record AdminCategoryResponse(Long id, String name, boolean active, Instant createdAt) {

    public static AdminCategoryResponse from(Category category) {
        return new AdminCategoryResponse(category.getId(), category.getName(), category.isActive(),
                category.getCreatedAt());
    }
}
