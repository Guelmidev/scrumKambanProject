package com.agileorganizer.security;

import com.agileorganizer.team.InvitationResolutionService;
import com.agileorganizer.user.AuthProvider;
import com.agileorganizer.user.ThemePreference;
import com.agileorganizer.user.User;
import com.agileorganizer.user.UserRepository;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.util.Locale;

@Component
public class OAuth2SuccessHandler implements AuthenticationSuccessHandler {

    private final UserRepository userRepository;
    private final InvitationResolutionService invitationResolutionService;
    private final JwtService jwtService;
    private final String frontendUrl;

    public OAuth2SuccessHandler(UserRepository userRepository,
                                InvitationResolutionService invitationResolutionService,
                                JwtService jwtService,
                                @Value("${app.frontend-url:http://localhost:5173}") String frontendUrl) {
        this.userRepository = userRepository;
        this.invitationResolutionService = invitationResolutionService;
        this.jwtService = jwtService;
        this.frontendUrl = frontendUrl.endsWith("/") ? frontendUrl.substring(0, frontendUrl.length() - 1) : frontendUrl;
    }

    @Override
    @Transactional
    public void onAuthenticationSuccess(HttpServletRequest request,
                                        HttpServletResponse response,
                                        Authentication authentication) throws IOException, ServletException {
        OAuth2User oauth2User = (OAuth2User) authentication.getPrincipal();
        String rawEmail = oauth2User.getAttribute("email");
        if (rawEmail == null || rawEmail.isBlank()) {
            response.sendRedirect(frontendUrl + "/login?error=missing_email");
            return;
        }
        String email = rawEmail.trim().toLowerCase(Locale.ROOT);
        String name = oauth2User.getAttribute("name");
        String picture = oauth2User.getAttribute("picture");

        User user = userRepository.findByEmailIgnoreCase(email).orElseGet(() -> {
            User created = new User();
            created.setEmail(email);
            created.setName(name != null && !name.isBlank() ? name.trim() : email.split("@")[0]);
            created.setPasswordHash(null);
            created.setAuthProvider(AuthProvider.GOOGLE);
            created.setAvatarUrl(picture);
            created.setThemePreference(ThemePreference.SYSTEM);
            return userRepository.save(created);
        });

        // Update avatar if previously missing, without overwriting passwordHash or teams
        if (user.getAvatarUrl() == null && picture != null && !picture.isBlank()) {
            user.setAvatarUrl(picture);
            userRepository.save(user);
        }

        invitationResolutionService.resolvePendingEmailInvitations(user);

        String token = jwtService.generateToken(user);
        ResponseCookie cookie = jwtService.createSessionCookie(token);
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
        response.sendRedirect(frontendUrl + "/auth/callback");
    }
}
