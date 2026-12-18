package com.koonage.servicerequests.auth;

import java.util.Optional;
import java.util.UUID;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.koonage.servicerequests.auth.RefreshTokenService.Rotation;
import com.koonage.servicerequests.auth.dto.LoginRequest;
import com.koonage.servicerequests.auth.dto.RegisterRequest;
import com.koonage.servicerequests.auth.dto.TokenResponse;
import com.koonage.servicerequests.common.error.ConflictException;
import com.koonage.servicerequests.common.error.UnauthorizedException;
import com.koonage.servicerequests.user.Credentials;
import com.koonage.servicerequests.user.Role;
import com.koonage.servicerequests.user.User;
import com.koonage.servicerequests.user.UserRepository;
import com.koonage.servicerequests.user.dto.UserResponse;

@Service
public class AuthService {

    private static final String INVALID_CREDENTIALS = "Invalid e-mail or password.";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AccessTokenService accessTokenService;
    private final RefreshTokenService refreshTokenService;
    private final LoginRateLimiter rateLimiter;
    /** Compared against when the account does not exist, so response time does not reveal registered e-mails. */
    private final String dummyPasswordHash;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder,
            AccessTokenService accessTokenService, RefreshTokenService refreshTokenService,
            LoginRateLimiter rateLimiter) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.accessTokenService = accessTokenService;
        this.refreshTokenService = refreshTokenService;
        this.rateLimiter = rateLimiter;
        this.dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    @Transactional
    public UserResponse register(RegisterRequest request) {
        String email = Credentials.normalizeEmail(request.email());
        Credentials.requireHashablePassword("password", request.password());
        if (userRepository.existsByEmail(email)) {
            throw new ConflictException("An account with this e-mail address already exists.");
        }
        User user = new User(email, passwordEncoder.encode(request.password()), request.fullName(), Role.CUSTOMER);
        return UserResponse.from(userRepository.saveAndFlush(user));
    }

    @Transactional
    public TokenResponse login(LoginRequest request, String clientIp) {
        String email = Credentials.normalizeEmail(request.email());
        rateLimiter.checkAllowed(clientIp, email);
        Optional<User> user = userRepository.findByEmail(email);
        // Passwords longer than BCrypt's 72-byte limit can never have been registered.
        boolean passwordMatches = Credentials.meetsLengthLimit(request.password())
                && passwordEncoder.matches(request.password(),
                        user.map(User::getPasswordHash).orElse(dummyPasswordHash));
        if (user.isEmpty() || !passwordMatches || !user.get().isActive()) {
            rateLimiter.recordFailure(email);
            throw new UnauthorizedException(INVALID_CREDENTIALS);
        }
        rateLimiter.recordSuccess(email);
        User account = user.get();
        IssuedToken refresh = refreshTokenService.issue(account, UUID.randomUUID());
        return tokens(accessTokenService.issue(account.getId(), account.getRole()), refresh);
    }

    /** Not transactional itself: the rotation must commit a family revocation even when it fails. */
    public TokenResponse refresh(String refreshToken) {
        Rotation rotation = refreshTokenService.rotate(refreshToken);
        return tokens(accessTokenService.issue(rotation.userId(), rotation.role()), rotation.refreshToken());
    }

    public void logout(String refreshToken, UUID userId) {
        refreshTokenService.revokeFamily(refreshToken, userId);
    }

    private static TokenResponse tokens(IssuedToken access, IssuedToken refresh) {
        return new TokenResponse("Bearer", access.value(), access.expiresAt(), refresh.value(), refresh.expiresAt());
    }
}
