package com.agileorganizer.user;

import com.agileorganizer.exception.BusinessException;
import com.agileorganizer.user.dto.UpdateProfileRequest;
import com.agileorganizer.user.dto.UserProfileResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class UserService {

    private final UserRepository userRepository;

    public UserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public UserProfileResponse getProfile(UUID userId) {
        User user = findByIdOrThrow(userId);
        return UserProfileResponse.from(user);
    }

    @Transactional
    public UserProfileResponse updateProfile(UUID userId, UpdateProfileRequest request) {
        User user = findByIdOrThrow(userId);
        if (request.name() != null) {
            String trimmed = request.name().trim();
            if (trimmed.isEmpty()) {
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "VALIDATION_ERROR",
                        "El nombre no puede estar vacío.",
                        "Introduce un nombre válido."
                );
            }
            user.setName(trimmed);
        }
        if (request.githubUsername() != null) {
            String trimmed = request.githubUsername().trim();
            user.setGithubUsername(trimmed.isEmpty() ? null : trimmed);
        }
        if (request.themePreference() != null) {
            user.setThemePreference(request.themePreference());
        }
        return UserProfileResponse.from(userRepository.save(user));
    }

    @Transactional(readOnly = true)
    public User findByIdOrThrow(UUID userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Usuario no encontrado.",
                        "Vuelve a iniciar sesión."
                ));
    }
}
