package com.agileorganizer.auth;

import com.agileorganizer.auth.dto.LoginRequest;
import com.agileorganizer.auth.dto.RegisterRequest;
import com.agileorganizer.exception.BusinessException;
import com.agileorganizer.security.JwtService;
import com.agileorganizer.team.InvitationResolutionService;
import com.agileorganizer.user.AuthProvider;
import com.agileorganizer.user.ThemePreference;
import com.agileorganizer.user.User;
import com.agileorganizer.user.UserRepository;
import com.agileorganizer.user.dto.UserProfileResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Map;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final InvitationResolutionService invitationResolutionService;

    public AuthService(UserRepository userRepository,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService,
                       InvitationResolutionService invitationResolutionService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.invitationResolutionService = invitationResolutionService;
    }

    @Transactional
    public AuthResult register(RegisterRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "EMAIL_ALREADY_EXISTS",
                    "Ya existe una cuenta registrada con ese correo electrónico.",
                    "Inicia sesión o utiliza Google si ya tienes cuenta con ese email.",
                    Map.of("email", normalizedEmail)
            );
        }

        User user = new User();
        user.setName(request.name().trim());
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setAuthProvider(AuthProvider.LOCAL);
        user.setThemePreference(ThemePreference.SYSTEM);
        try {
            user = userRepository.saveAndFlush(user);
        } catch (org.springframework.dao.DataIntegrityViolationException ex) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "EMAIL_ALREADY_EXISTS",
                    "Ya existe una cuenta registrada con ese correo electrónico.",
                    "Inicia sesión o utiliza Google si ya tienes cuenta con ese email.",
                    Map.of("email", normalizedEmail)
            );
        }

        invitationResolutionService.resolvePendingEmailInvitations(user);

        String token = jwtService.generateToken(user);
        return new AuthResult(UserProfileResponse.from(user), token);
    }

    @Transactional(readOnly = true)
    public AuthResult login(LoginRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        User user = userRepository.findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(this::invalidCredentialsException);

        if (user.getPasswordHash() == null || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw invalidCredentialsException();
        }

        String token = jwtService.generateToken(user);
        return new AuthResult(UserProfileResponse.from(user), token);
    }

    private BusinessException invalidCredentialsException() {
        return new BusinessException(
                HttpStatus.UNAUTHORIZED,
                "UNAUTHORIZED",
                "Credenciales incorrectas.",
                "Verifica tu email y contraseña, o inicia sesión con Google."
        );
    }

    public record AuthResult(UserProfileResponse profile, String token) {
    }
}
