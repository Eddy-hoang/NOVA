package com.nova.user;

import com.nova.security.CurrentUser;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Returns authenticated user profile matching public-api.v1.yaml GET /api/v1/users/me. */
@RestController
@RequestMapping("/api/v1/users")
public class UserController {

    private final UserRepository userRepository;
    private final UserRoleRepository userRoleRepository;

    public UserController(UserRepository userRepository, UserRoleRepository userRoleRepository) {
        this.userRepository = userRepository;
        this.userRoleRepository = userRoleRepository;
    }

    @GetMapping("/me")
    public UserProfileResponse me(Authentication authentication) {
        CurrentUser current = CurrentUser.from(authentication);
        User user =
                userRepository
                        .findById(current.userId())
                        .orElseThrow();
        List<String> roles = userRoleRepository.findRoleNamesByUserId(user.getId());
        return new UserProfileResponse(
                user.getId(), user.getTenantId(), user.getEmail(), user.getDisplayName(), roles);
    }

    public record UserProfileResponse(
            UUID id, UUID tenantId, String email, String displayName, List<String> roles) {}
}
