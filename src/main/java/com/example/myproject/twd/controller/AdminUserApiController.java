package com.example.myproject.twd.controller;

import com.example.myproject.twd.entity.User;
import com.example.myproject.twd.repository.CustomerRepository;
import com.example.myproject.twd.repository.ShoppingCartItemRepository;
import com.example.myproject.twd.repository.ShoppingCartRepository;
import com.example.myproject.twd.repository.UserRepository;
import com.example.myproject.twd.service.ApiAccess;
import com.example.myproject.twd.service.UserService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/users")
public class AdminUserApiController {

    private static final String AVATAR_URL_PREFIX = "/uploads/avatars/";

    private final UserRepository userRepository;
    private final UserService userService;
    private final CustomerRepository customerRepository;
    private final ShoppingCartRepository cartRepository;
    private final ShoppingCartItemRepository cartItemRepository;
    private final ApiAccess apiAccess;
    private final Path avatarDirectory;

    public AdminUserApiController(
            UserRepository userRepository,
            UserService userService,
            CustomerRepository customerRepository,
            ShoppingCartRepository cartRepository,
            ShoppingCartItemRepository cartItemRepository,
            ApiAccess apiAccess,
            @Value("${app.upload-dir:${user.dir}/uploads}") String uploadDirectory) {
        this.userRepository = userRepository;
        this.userService = userService;
        this.customerRepository = customerRepository;
        this.cartRepository = cartRepository;
        this.cartItemRepository = cartItemRepository;
        this.apiAccess = apiAccess;
        this.avatarDirectory = Path.of(uploadDirectory).toAbsolutePath().normalize().resolve("avatars");
    }

    @GetMapping
    public List<UserSummaryDto> getAll(HttpSession session) {
        apiAccess.requireAdmin(session);
        return userRepository.findAll().stream()
                .map(AdminUserApiController::toDto)
                .toList();
    }

    @GetMapping("/{id}")
    public UserSummaryDto getById(@PathVariable Long id, HttpSession session) {
        apiAccess.requireAdmin(session);
        return toDto(findUser(id));
    }

    @PostMapping
    public ResponseEntity<UserSummaryDto> create(
            @Valid @RequestBody CreateUserRequest request,
            HttpSession session) {
        apiAccess.requireAdmin(session);

        String username = request.username().trim();
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByUsername(username)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Username already exists");
        }
        if (userRepository.existsByEmail(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email already exists");
        }

        User user = new User();
        user.setUsername(username);
        user.setEmail(email);
        user.setFullName(blankToNull(request.fullName()));
        user.setPhoneNumber(blankToNull(request.phoneNumber()));
        user.setPassword(userService.encodeRawPassword(request.password()));
        user.setHasPassword(true);
        user.setRole(normalizeRole(request.role()));
        user.setAuthProvider("LOCAL");
        user.setEmailVerified(true);
        user.setCreatedAt(LocalDateTime.now());

        User saved = userRepository.save(user);
        userService.syncCustomerFromUser(saved);
        return ResponseEntity.status(HttpStatus.CREATED).body(toDto(saved));
    }

    @PutMapping("/{id}")
    public UserSummaryDto update(
            @PathVariable Long id,
            @Valid @RequestBody UpdateUserRequest request,
            HttpSession session) {
        apiAccess.requireAdmin(session);
        User user = findUser(id);

        String username = request.username().trim();
        String email = request.email().trim().toLowerCase(Locale.ROOT);

        userRepository.findByUsername(username)
                .filter(existing -> !existing.getId().equals(id))
                .ifPresent(existing -> {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "Username already exists");
                });
        userRepository.findByEmail(email)
                .filter(existing -> !existing.getId().equals(id))
                .ifPresent(existing -> {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "Email already exists");
                });

        String targetRole = normalizeRole(request.role());
        if (isCurrentSessionUser(session, user) && !UserService.hasAdminRole(targetRole)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Administrators cannot remove their own admin role");
        }

        String oldEmail = user.getEmail();
        user.setUsername(username);
        user.setEmail(email);
        user.setFullName(blankToNull(request.fullName()));
        user.setPhoneNumber(blankToNull(request.phoneNumber()));
        user.setRole(targetRole);
        if (request.password() != null && !request.password().isBlank()) {
            if (request.password().length() < 8) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password must be at least 8 characters");
            }
            user.setPassword(userService.encodeRawPassword(request.password()));
            user.setHasPassword(true);
        }

        User saved = userRepository.save(user);
        userService.syncCustomerFromUser(saved);
        if (oldEmail != null && !oldEmail.equalsIgnoreCase(saved.getEmail())) {
            customerRepository.findByEmailIgnoreCase(oldEmail.trim()).ifPresent(customerRepository::delete);
        }
        refreshSessionIfSelf(session, saved);
        return toDto(saved);
    }

    @PutMapping("/{id}/role")
    public UserSummaryDto updateRole(
            @PathVariable Long id,
            @Valid @RequestBody RoleUpdateRequest request,
            HttpSession session) {
        apiAccess.requireAdmin(session);
        User user = findUser(id);
        String targetRole = normalizeRole(request.role());
        if (isCurrentSessionUser(session, user) && !UserService.hasAdminRole(targetRole)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Administrators cannot remove their own admin role");
        }
        user.setRole(targetRole);
        User saved = userRepository.save(user);
        refreshSessionIfSelf(session, saved);
        return toDto(saved);
    }

    @PostMapping("/{id}/avatar")
    public UserSummaryDto uploadAvatar(
            @PathVariable Long id,
            @RequestParam("image") MultipartFile image,
            HttpSession session) {
        apiAccess.requireAdmin(session);
        if (image == null || image.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Image file is required");
        }
        User user = findUser(id);
        String previousImage = user.getProfileImageUrl();
        String savedUrl = saveAvatarImage(image);
        user.setProfileImageUrl(savedUrl);
        User saved = userRepository.save(user);
        deleteLocalAvatarIfOwned(previousImage);
        refreshSessionIfSelf(session, saved);
        return toDto(saved);
    }

    @DeleteMapping("/{id}/avatar")
    public UserSummaryDto deleteAvatar(@PathVariable Long id, HttpSession session) {
        apiAccess.requireAdmin(session);
        User user = findUser(id);
        String previousImage = user.getProfileImageUrl();
        user.setProfileImageUrl(null);
        User saved = userRepository.save(user);
        deleteLocalAvatarIfOwned(previousImage);
        refreshSessionIfSelf(session, saved);
        return toDto(saved);
    }

    @DeleteMapping("/{id}")
    @Transactional
    public ResponseEntity<Void> delete(@PathVariable Long id, HttpSession session) {
        apiAccess.requireAdmin(session);
        User user = findUser(id);
        if (isCurrentSessionUser(session, user)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Administrators cannot delete their own account");
        }

        String avatarUrl = user.getProfileImageUrl();
        String email = user.getEmail();

        cartRepository.findByUserId(user.getId()).ifPresent(cart -> {
            cartItemRepository.deleteByCartId(cart.getId());
            cartRepository.delete(cart);
        });
        if (email != null && !email.isBlank()) {
            customerRepository.findByEmailIgnoreCase(email.trim()).ifPresent(customerRepository::delete);
        }
        try {
            userRepository.delete(user);
            userRepository.flush();
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Cannot delete user while referenced by existing records");
        }
        deleteLocalAvatarIfOwned(avatarUrl);
        return ResponseEntity.noContent().build();
    }

    private User findUser(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User account not found"));
    }

    private boolean isCurrentSessionUser(HttpSession session, User target) {
        if (session == null || target == null) {
            return false;
        }
        Long sessionUserId = AuthSessionSupport.extractUserId(session);
        if (sessionUserId != null && Objects.equals(sessionUserId, target.getId())) {
            return true;
        }
        Object rawUsername = session.getAttribute("username");
        return rawUsername instanceof String sessionUsername
                && target.getUsername() != null
                && sessionUsername.equalsIgnoreCase(target.getUsername());
    }

    private void refreshSessionIfSelf(HttpSession session, User updated) {
        if (isCurrentSessionUser(session, updated)) {
            session.setAttribute("username", updated.getUsername());
            session.setAttribute("userRole", updated.getRole());
            session.setAttribute("profileImageUrl", updated.getProfileImageUrl());
            session.setAttribute("user", updated);
        }
    }

    private String normalizeRole(String role) {
        if (role == null || role.isBlank()) {
            return "ROLE_USER";
        }
        String normalized = role.trim().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case "ROLE_ADMIN", "ADMIN" -> "ROLE_ADMIN";
            case "ROLE_USER", "USER", "CUSTOMER" -> "ROLE_USER";
            default -> throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Role must be ROLE_USER or ROLE_ADMIN");
        };
    }

    private String blankToNull(String value) {
        return value != null && !value.trim().isEmpty() ? value.trim() : null;
    }

    private String saveAvatarImage(MultipartFile image) {
        if (image.getSize() > 5 * 1024 * 1024) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Profile image must be 5 MB or smaller");
        }
        String contentType = image.getContentType() != null
                ? image.getContentType().toLowerCase(Locale.ROOT)
                : "";
        String extension = switch (contentType) {
            case "image/jpeg", "image/jpg" -> ".jpg";
            case "image/png" -> ".png";
            case "image/webp" -> ".webp";
            case "image/gif" -> ".gif";
            default -> throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Only JPEG, PNG, WebP, or GIF images are allowed");
        };

        String fileName = UUID.randomUUID() + extension;
        try {
            Files.createDirectories(avatarDirectory);
            image.transferTo(avatarDirectory.resolve(fileName));
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Unable to save profile image", e);
        }
        return AVATAR_URL_PREFIX + fileName;
    }

    private void deleteLocalAvatarIfOwned(String imageUrl) {
        if (imageUrl == null || !imageUrl.startsWith(AVATAR_URL_PREFIX)) {
            return;
        }
        String relativeName = imageUrl.substring(AVATAR_URL_PREFIX.length());
        if (relativeName.isBlank() || relativeName.contains("/") || relativeName.contains("\\") || relativeName.contains("..")) {
            return;
        }
        Path target = avatarDirectory.resolve(relativeName).normalize();
        if (target.startsWith(avatarDirectory)) {
            try {
                Files.deleteIfExists(target);
            } catch (IOException ignored) {
            }
        }
    }

    private static UserSummaryDto toDto(User user) {
        return new UserSummaryDto(
                user.getId(),
                user.getUsername(),
                user.getFullName(),
                user.getEmail(),
                user.getPhoneNumber(),
                user.getProfileImageUrl(),
                user.getRole(),
                user.getAuthProvider(),
                user.getCreatedAt(),
                user.getLastLogin());
    }

    public record UserSummaryDto(
            Long id,
            String username,
            String fullName,
            String email,
            String phoneNumber,
            String profileImageUrl,
            String role,
            String authProvider,
            LocalDateTime createdAt,
            LocalDateTime lastLogin) {
    }

    public record CreateUserRequest(
            @NotBlank @Size(max = 100) String username,
            @Size(max = 150) String fullName,
            @NotBlank @Email @Size(max = 150) String email,
            @Size(max = 50) String phoneNumber,
            @NotBlank @Size(min = 8, max = 100) String password,
            String role) {
    }

    public record UpdateUserRequest(
            @NotBlank @Size(max = 100) String username,
            @Size(max = 150) String fullName,
            @NotBlank @Email @Size(max = 150) String email,
            @Size(max = 50) String phoneNumber,
            @Size(max = 100) String password,
            String role) {
    }

    public record RoleUpdateRequest(@NotBlank String role) {
    }
}
