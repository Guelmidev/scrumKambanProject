package com.agileorganizer.auth;

import com.agileorganizer.auth.dto.LoginRequest;
import com.agileorganizer.auth.dto.RegisterRequest;
import com.agileorganizer.exception.BusinessException;
import com.agileorganizer.security.JwtService;
import com.agileorganizer.user.dto.UserProfileResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final int MAX_LOGIN_ATTEMPTS = 20;
    private static final long WINDOW_SECONDS = 60;
    private static final int EVICTION_INTERVAL = 100;
    private static final int MAX_TRACKED_IPS = 1000;

    private final AuthService authService;
    private final JwtService jwtService;
    private final boolean rateLimitEnabled;
    private final Map<String, Deque<Instant>> attemptsByIp = new ConcurrentHashMap<>();
    private final AtomicInteger rateLimitChecks = new AtomicInteger(0);

    public AuthController(AuthService authService, JwtService jwtService, Environment environment) {
        this.authService = authService;
        this.jwtService = jwtService;
        this.rateLimitEnabled = Arrays.stream(environment.getActiveProfiles())
                .noneMatch(p -> p.equalsIgnoreCase("test"));
    }

    @PostMapping("/register")
    public ResponseEntity<UserProfileResponse> register(@Valid @RequestBody RegisterRequest request) {
        AuthService.AuthResult result = authService.register(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .header(HttpHeaders.SET_COOKIE, jwtService.createSessionCookie(result.token()).toString())
                .body(result.profile());
    }

    @PostMapping("/login")
    public ResponseEntity<UserProfileResponse> login(@Valid @RequestBody LoginRequest request,
                                                     HttpServletRequest httpRequest) {
        if (rateLimitEnabled) {
            enforceLoginRateLimit(httpRequest.getRemoteAddr());
        }
        AuthService.AuthResult result = authService.login(request);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, jwtService.createSessionCookie(result.token()).toString())
                .body(result.profile());
    }

    private void enforceLoginRateLimit(String ip) {
        String key = ip != null ? ip : "unknown";
        Instant now = Instant.now();
        Instant cutoff = now.minusSeconds(WINDOW_SECONDS);

        if (rateLimitChecks.incrementAndGet() % EVICTION_INTERVAL == 0 || attemptsByIp.size() > MAX_TRACKED_IPS) {
            evictExpiredRateLimitEntries(cutoff);
        }

        boolean[] exceeded = {false};
        attemptsByIp.compute(key, (ignored, existing) -> {
            Deque<Instant> timestamps = existing != null ? existing : new ArrayDeque<>();
            while (!timestamps.isEmpty() && timestamps.peekFirst().isBefore(cutoff)) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= MAX_LOGIN_ATTEMPTS) {
                exceeded[0] = true;
            } else {
                timestamps.addLast(now);
            }
            return timestamps;
        });

        if (exceeded[0]) {
            throw new BusinessException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "RATE_LIMIT_EXCEEDED",
                    "Demasiados intentos de inicio de sesión.",
                    "Espera un minuto antes de volver a intentarlo."
            );
        }
    }

    private void evictExpiredRateLimitEntries(Instant cutoff) {
        attemptsByIp.forEach((k, q) -> attemptsByIp.computeIfPresent(k, (ignored, timestamps) -> {
            while (!timestamps.isEmpty() && timestamps.peekFirst().isBefore(cutoff)) {
                timestamps.pollFirst();
            }
            return timestamps.isEmpty() ? null : timestamps;
        }));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout() {
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, jwtService.createLogoutCookie().toString())
                .build();
    }
}
