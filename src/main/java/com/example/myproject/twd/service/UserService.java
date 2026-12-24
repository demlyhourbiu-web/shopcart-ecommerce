package com.example.myproject.twd.service;

import com.example.myproject.twd.entity.Customer;
import com.example.myproject.twd.entity.User;
import com.example.myproject.twd.repository.CustomerRepository;
import com.example.myproject.twd.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Locale;
import java.util.Optional;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final SecureRandom secureRandom = new SecureRandom();
    private CustomerRepository customerRepository;

    public UserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Autowired(required = false)
    public void setCustomerRepository(CustomerRepository customerRepository) {
        this.customerRepository = customerRepository;
    }

    public String register(User user) {
        if (userRepository.existsByUsername(user.getUsername())) {
            return "Username already exists!";
        }
        if (userRepository.existsByEmail(user.getEmail())) {
            return "Email already exists!";
        }
        // BCrypt Password Hashing
        user.setPassword(encoder.encode(user.getPassword()));
        user.setHasPassword(true);
        if (user.getAuthProvider() == null || user.getAuthProvider().isBlank()) {
            user.setAuthProvider("LOCAL");
        }
        if (user.getCreatedAt() == null) {
            user.setCreatedAt(LocalDateTime.now());
        }
        userRepository.save(user);
        syncCustomerFromUser(user);
        return "success";
    }

    public User login(String usernameOrEmail, String password) {
        if (usernameOrEmail == null || usernameOrEmail.isBlank() || password == null || password.isEmpty()) {
            return null;
        }
        String key = usernameOrEmail.trim();
        User user = userRepository.findByUsername(key)
                .or(() -> userRepository.findByEmailIgnoreCase(key))
                .orElse(null);
        if (user != null && user.isHasPassword()
                && user.getPassword() != null && !user.getPassword().isBlank()
                && encoder.matches(password, user.getPassword())) {
            user.setLastLogin(LocalDateTime.now());
            userRepository.save(user);
            return user;
        }
        return null;
    }

    public Optional<User> findByUsername(String username) {
        return userRepository.findByUsername(username);
    }

    public Optional<User> findById(Long id) {
        return userRepository.findById(id);
    }

    public String encodeRawPassword(String rawPassword) {
        return encoder.encode(rawPassword);
    }

    public static boolean hasAdminRole(String role) {
        if (role == null) {
            return false;
        }
        String normalized = role.trim().toUpperCase(Locale.ROOT);
        return "ROLE_ADMIN".equals(normalized) || "ADMIN".equals(normalized);
    }

    public boolean isAdmin(String username) {
        return username != null && userRepository.findByUsername(username)
                .map(user -> hasAdminRole(user.getRole()))
                .orElse(false);
    }

    public long getTotalUsersCount() {
        return userRepository.count();
    }

    public User updateProfile(Long userId, String fullName, String email, String phoneNumber) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User account not found."));
        String normalizedEmail = email != null ? email.trim().toLowerCase(Locale.ROOT) : "";
        if (normalizedEmail.isEmpty()) {
            throw new IllegalArgumentException("Email address is required.");
        }
        Optional<User> existingEmail = userRepository.findByEmail(normalizedEmail);
        if (existingEmail.isPresent() && !existingEmail.get().getId().equals(userId)) {
            throw new IllegalArgumentException("Email already exists!");
        }
        user.setFullName(fullName != null && !fullName.trim().isEmpty() ? fullName.trim() : null);
        user.setEmail(normalizedEmail);
        user.setPhoneNumber(phoneNumber != null && !phoneNumber.trim().isEmpty() ? phoneNumber.trim() : null);
        User saved = userRepository.save(user);
        syncCustomerFromUser(saved);
        return saved;
    }

    public User updateProfileImage(Long userId, String profileImageUrl) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User account not found."));
        String normalized = profileImageUrl != null && !profileImageUrl.trim().isEmpty()
                ? profileImageUrl.trim()
                : null;
        user.setProfileImageUrl(normalized);
        return userRepository.save(user);
    }

    public User removeProfileImage(Long userId) {
        return updateProfileImage(userId, null);
    }

    public User setPassword(Long userId, String newPassword, String confirmPassword) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User account not found."));
        if (user.isHasPassword()) {
            throw new IllegalArgumentException("Password is already set. Use Change Password instead.");
        }
        validatePasswordPair(newPassword, confirmPassword);
        user.setPassword(encoder.encode(newPassword));
        user.setHasPassword(true);
        return userRepository.save(user);
    }

    public void changePassword(Long userId, String currentPassword, String newPassword, String confirmPassword) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User account not found."));
        if (!user.isHasPassword()) {
            throw new IllegalArgumentException("No password is set on this account yet. Use Set New Password first.");
        }
        if (currentPassword == null || user.getPassword() == null
                || !encoder.matches(currentPassword, user.getPassword())) {
            throw new IllegalArgumentException("Current password is incorrect.");
        }
        validatePasswordPair(newPassword, confirmPassword);
        user.setPassword(encoder.encode(newPassword));
        user.setHasPassword(true);
        userRepository.save(user);
    }

    private void validatePasswordPair(String newPassword, String confirmPassword) {
        if (newPassword == null || newPassword.length() < 8) {
            throw new IllegalArgumentException("New password must be at least 8 characters!");
        }
        if (newPassword.length() > 72) {
            throw new IllegalArgumentException("New password must be at most 72 characters!");
        }
        if (confirmPassword == null || !newPassword.equals(confirmPassword)) {
            throw new IllegalArgumentException("New passwords do not match!");
        }
    }

    /**
     * Finds an existing user linked to the Google account or email, or registers a new user automatically.
     */
    public User findOrCreateGoogleUser(String googleId, String email, String fullName) {
        return findOrCreateGoogleUser(googleId, email, fullName, null);
    }

    public User findOrCreateGoogleUser(String googleId, String email, String fullName, String pictureUrl) {
        String normalizedGoogleId = googleId != null ? googleId.trim() : "";
        String normalizedEmail = email != null ? email.trim().toLowerCase(Locale.ROOT) : "";
        String normalizedPicture = pictureUrl != null && !pictureUrl.trim().isEmpty() ? pictureUrl.trim() : null;
        if (normalizedGoogleId.isEmpty() || normalizedEmail.isEmpty()) {
            throw new IllegalArgumentException("Google account ID and email are required.");
        }

        Optional<User> existing = userRepository.findByGoogleId(normalizedGoogleId);
        if (existing.isEmpty()) {
            existing = userRepository.findByEmailIgnoreCase(normalizedEmail);
        }

        if (existing.isPresent()) {
            User user = existing.get();
            if (user.getGoogleId() == null || user.getGoogleId().isBlank()) {
                user.setGoogleId(normalizedGoogleId);
            }
            if ((user.getFullName() == null || user.getFullName().isBlank())
                    && fullName != null && !fullName.isBlank()) {
                user.setFullName(fullName.trim());
            }
            if (normalizedPicture != null && shouldSyncExternalPicture(user.getProfileImageUrl())) {
                user.setProfileImageUrl(normalizedPicture);
            }
            if (user.getHasPassword() == null) {
                user.setHasPassword(user.isHasPassword());
            }
            user.setEmailVerified(true);
            user.setLastLogin(LocalDateTime.now());
            User savedExisting = userRepository.save(user);
            syncCustomerFromUser(savedExisting);
            return savedExisting;
        }

        User newUser = new User();
        newUser.setUsername(generateUniqueUsername(normalizedEmail));
        newUser.setEmail(normalizedEmail);
        newUser.setFullName(fullName != null && !fullName.isBlank() ? fullName.trim() : null);
        newUser.setProfileImageUrl(normalizedPicture);
        newUser.setPassword(generateUnusablePasswordHash());
        newUser.setHasPassword(false);
        newUser.setRole("ROLE_USER");
        newUser.setGoogleId(normalizedGoogleId);
        newUser.setAuthProvider("GOOGLE");
        newUser.setEmailVerified(true);
        newUser.setCreatedAt(LocalDateTime.now());
        newUser.setLastLogin(LocalDateTime.now());
        User savedNew = userRepository.save(newUser);
        syncCustomerFromUser(savedNew);
        return savedNew;
    }

    /**
     * Links an existing user by email or creates a new passwordless EMAIL_OTP user after OTP verification.
     */
    public User findOrCreateEmailOtpUser(String email, String fullName) {
        String normalizedEmail = email != null ? email.trim().toLowerCase(Locale.ROOT) : "";
        if (normalizedEmail.isEmpty()) {
            throw new IllegalArgumentException("Email address is required.");
        }

        Optional<User> existing = userRepository.findByEmailIgnoreCase(normalizedEmail);
        if (existing.isPresent()) {
            User user = existing.get();
            if ((user.getFullName() == null || user.getFullName().isBlank())
                    && fullName != null && !fullName.isBlank()) {
                user.setFullName(fullName.trim());
            }
            if (user.getHasPassword() == null) {
                user.setHasPassword(user.isHasPassword());
            }
            user.setEmailVerified(true);
            user.setLastLogin(LocalDateTime.now());
            User savedExisting = userRepository.save(user);
            syncCustomerFromUser(savedExisting);
            return savedExisting;
        }

        User newUser = new User();
        newUser.setUsername(generateUniqueUsername(normalizedEmail));
        newUser.setEmail(normalizedEmail);
        newUser.setFullName(fullName != null && !fullName.isBlank() ? fullName.trim() : null);
        newUser.setPassword(generateUnusablePasswordHash());
        newUser.setHasPassword(false);
        newUser.setRole("ROLE_USER");
        newUser.setAuthProvider("EMAIL_OTP");
        newUser.setEmailVerified(true);
        newUser.setCreatedAt(LocalDateTime.now());
        newUser.setLastLogin(LocalDateTime.now());
        User savedNew = userRepository.save(newUser);
        syncCustomerFromUser(savedNew);
        return savedNew;
    }

    private String generateUnusablePasswordHash() {
        byte[] randomSecret = new byte[32];
        secureRandom.nextBytes(randomSecret);
        return encoder.encode(Base64.getUrlEncoder().withoutPadding().encodeToString(randomSecret));
    }

    public void syncCustomerFromUser(User user) {
        if (customerRepository == null || user == null || user.getEmail() == null || user.getEmail().isBlank()) {
            return;
        }
        String email = user.getEmail().trim().toLowerCase(Locale.ROOT);
        Customer customer = customerRepository.findByEmailIgnoreCase(email).orElseGet(Customer::new);
        String displayName = user.getFullName() != null && !user.getFullName().isBlank()
                ? user.getFullName().trim()
                : user.getUsername();
        if (customer.getId() == null) {
            customer.setEmail(email);
            customer.setFullName(displayName);
            customer.setPhoneNumber(user.getPhoneNumber());
            customerRepository.save(customer);
        } else {
            customer.setFullName(displayName);
            if (user.getPhoneNumber() != null && !user.getPhoneNumber().isBlank()) {
                customer.setPhoneNumber(user.getPhoneNumber());
            }
            customerRepository.save(customer);
        }
    }

    private boolean shouldSyncExternalPicture(String currentImageUrl) {
        if (currentImageUrl == null || currentImageUrl.isBlank()) {
            return true;
        }
        String trimmed = currentImageUrl.trim().toLowerCase(Locale.ROOT);
        return trimmed.startsWith("http://") || trimmed.startsWith("https://");
    }

    private String generateUniqueUsername(String email) {
        int atIndex = email.indexOf('@');
        String base = (atIndex > 0 ? email.substring(0, atIndex) : email)
                .replaceAll("[^a-zA-Z0-9._-]", "_")
                .replaceAll("^_+|_+$", "");
        if (base.isEmpty()) {
            base = "google_user";
        }
        if (base.length() > 80) {
            base = base.substring(0, 80);
        }
        String candidate = base;
        int suffix = 2;
        while (userRepository.existsByUsername(candidate)) {
            candidate = base + "_" + suffix;
            suffix++;
        }
        return candidate;
    }
}
