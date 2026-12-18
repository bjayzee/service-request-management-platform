package com.koonage.servicerequests.user;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.koonage.servicerequests.common.error.NotFoundException;
import com.koonage.servicerequests.common.security.PrincipalLookup;
import com.koonage.servicerequests.common.web.PageResponse;
import com.koonage.servicerequests.user.dto.UserResponse;

@Service
public class UserService implements PrincipalLookup {

    private final UserRepository userRepository;

    public UserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> findActiveRole(UUID userId) {
        return userRepository.findById(userId).filter(User::isActive).map(user -> user.getRole().name());
    }

    @Transactional(readOnly = true)
    public UserResponse getProfile(UUID userId) {
        return userRepository.findById(userId).map(UserResponse::from)
                .orElseThrow(() -> new NotFoundException("User not found"));
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('ADMIN')")
    public PageResponse<UserResponse> listUsers(Role role, Boolean active, int page, int size) {
        List<Specification<User>> filters = new ArrayList<>();
        if (role != null) {
            filters.add((root, query, cb) -> cb.equal(root.get("role"), role));
        }
        if (active != null) {
            filters.add((root, query, cb) -> cb.equal(root.get("active"), active));
        }
        PageRequest pageRequest = PageRequest.of(page, size, Sort.by("fullName").and(Sort.by("id")));
        return PageResponse.from(userRepository.findAll(Specification.allOf(filters), pageRequest)
                .map(UserResponse::from));
    }
}
