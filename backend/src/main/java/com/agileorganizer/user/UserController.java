package com.agileorganizer.user;

import com.agileorganizer.security.AuthenticatedUser;
import com.agileorganizer.user.dto.MyWorkResponse;
import com.agileorganizer.user.dto.UpdateProfileRequest;
import com.agileorganizer.user.dto.UserProfileResponse;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;
    private final MyWorkService myWorkService;

    public UserController(UserService userService, MyWorkService myWorkService) {
        this.userService = userService;
        this.myWorkService = myWorkService;
    }

    @GetMapping("/me")
    public UserProfileResponse getMe(@AuthenticationPrincipal AuthenticatedUser principal) {
        return userService.getProfile(principal.id());
    }

    @PatchMapping("/me")
    public UserProfileResponse updateMe(@AuthenticationPrincipal AuthenticatedUser principal,
                                        @Valid @RequestBody UpdateProfileRequest request) {
        return userService.updateProfile(principal.id(), request);
    }

    @GetMapping("/me/work")
    public MyWorkResponse getMyWork(@AuthenticationPrincipal AuthenticatedUser principal) {
        return myWorkService.getMyWork(principal.id());
    }
}
