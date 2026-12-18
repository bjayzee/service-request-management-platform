package com.koonage.servicerequests.category;

import java.time.Clock;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.koonage.servicerequests.common.error.ConflictException;
import com.koonage.servicerequests.common.error.NotFoundException;
import com.koonage.servicerequests.common.security.CurrentUser;
import com.koonage.servicerequests.user.UserRepository;

/**
 * Category reference data. Categories are never deleted: deactivation hides a category from customers and blocks
 * its use on new requests, while existing requests keep it. Names are unique regardless of case (also enforced by a
 * database index). Every change is recorded in the append-only category history, in the same transaction.
 */
@Service
public class CategoryService {

    private static final Logger log = LoggerFactory.getLogger(CategoryService.class);

    private final CategoryRepository categories;
    private final CategoryHistoryRepository history;
    private final UserRepository users;
    private final Clock clock;

    public CategoryService(CategoryRepository categories, CategoryHistoryRepository history, UserRepository users,
            Clock clock) {
        this.categories = categories;
        this.history = history;
        this.users = users;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<CategoryResponse> listActive() {
        return categories.findByActiveTrueOrderByNameAsc().stream().map(CategoryResponse::from).toList();
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('ADMIN')")
    public List<AdminCategoryResponse> listAll() {
        return categories.findAllByOrderByNameAsc().stream().map(AdminCategoryResponse::from).toList();
    }

    @Transactional
    @PreAuthorize("hasRole('ADMIN')")
    public AdminCategoryResponse create(CurrentUser actor, CategoryNameRequest command) {
        if (categories.existsByNameIgnoreCase(command.name())) {
            throw duplicate(command.name());
        }
        Category category = categories.saveAndFlush(new Category(command.name()));
        record(category, CategoryAction.CREATED, null, category.getName(), actor, command.comment());
        log.info("Category {} created", category.getId());
        return AdminCategoryResponse.from(category);
    }

    /**
     * Renames a category; the new name appears on existing requests too. Changing only the letter case is allowed.
     * Sending the current name is a no-op.
     */
    @Transactional
    @PreAuthorize("hasRole('ADMIN')")
    public AdminCategoryResponse rename(CurrentUser actor, Long id, CategoryNameRequest command) {
        Category category = find(id);
        String previous = category.getName();
        if (previous.equals(command.name())) {
            return AdminCategoryResponse.from(category);
        }
        if (categories.existsByNameIgnoreCaseAndIdNot(command.name(), id)) {
            throw duplicate(command.name());
        }
        category.rename(command.name());
        record(category, CategoryAction.RENAMED, previous, command.name(), actor, command.comment());
        categories.flush();
        log.info("Category {} renamed", id);
        return AdminCategoryResponse.from(category);
    }

    /** Deactivates or reactivates a category. Setting the current state is a no-op. */
    @Transactional
    @PreAuthorize("hasRole('ADMIN')")
    public AdminCategoryResponse changeActive(CurrentUser actor, Long id, CategoryActiveRequest command) {
        Category category = find(id);
        if (command.active() == category.isActive()) {
            return AdminCategoryResponse.from(category);
        }
        if (command.active()) {
            category.activate();
            record(category, CategoryAction.REACTIVATED, "INACTIVE", "ACTIVE", actor, command.comment());
        }
        else {
            category.deactivate();
            record(category, CategoryAction.DEACTIVATED, "ACTIVE", "INACTIVE", actor, command.comment());
        }
        categories.flush();
        log.info("Category {} {}", id, command.active() ? "reactivated" : "deactivated");
        return AdminCategoryResponse.from(category);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('ADMIN')")
    public List<CategoryHistoryResponse> history(Long id) {
        find(id);
        return history.findByCategoryIdOrderByChangedAtAscIdAsc(id).stream().map(CategoryHistoryResponse::from)
                .toList();
    }

    private void record(Category category, CategoryAction action, String from, String to, CurrentUser actor,
            String comment) {
        history.save(new CategoryHistoryEntry(category.getId(), action, from, to,
                users.getReferenceById(actor.id()), comment, clock.instant()));
    }

    private Category find(Long id) {
        return categories.findById(id).orElseThrow(() -> new NotFoundException("Category not found"));
    }

    private static ConflictException duplicate(String name) {
        return new ConflictException("A category named '" + name + "' already exists.");
    }
}
