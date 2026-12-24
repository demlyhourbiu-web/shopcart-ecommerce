package com.example.myproject.twd.service;

import com.example.myproject.twd.entity.User;
import com.example.myproject.twd.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private UserService userService;

    @Test
    void onlyAdminRolePassesAdminCheck() {
        User admin = new User();
        admin.setRole("ROLE_ADMIN");
        User plainAdmin = new User();
        plainAdmin.setRole("ADMIN");
        User lowercaseAdmin = new User();
        lowercaseAdmin.setRole("admin");
        User customer = new User();
        customer.setRole("ROLE_USER");
        when(userRepository.findByUsername("admin")).thenReturn(Optional.of(admin));
        when(userRepository.findByUsername("deesy@gmail.com")).thenReturn(Optional.of(plainAdmin));
        when(userRepository.findByUsername("admin2")).thenReturn(Optional.of(lowercaseAdmin));
        when(userRepository.findByUsername("customer")).thenReturn(Optional.of(customer));

        assertTrue(userService.isAdmin("admin"));
        assertTrue(userService.isAdmin("deesy@gmail.com"));
        assertTrue(userService.isAdmin("admin2"));
        assertFalse(userService.isAdmin("customer"));
        assertFalse(userService.isAdmin(null));
    }

    @Test
    void findOrCreateGoogleUserCreatesNewUserWithUniqueUsername() {
        when(userRepository.findByGoogleId("sub-1")).thenReturn(Optional.empty());
        when(userRepository.findByEmailIgnoreCase("jane.doe@gmail.com")).thenReturn(Optional.empty());
        when(userRepository.existsByUsername("jane.doe")).thenReturn(true);
        when(userRepository.existsByUsername("jane.doe_2")).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        User created = userService.findOrCreateGoogleUser("sub-1", "Jane.Doe@Gmail.com", "Jane Doe");

        assertEquals("jane.doe_2", created.getUsername());
        assertEquals("jane.doe@gmail.com", created.getEmail());
        assertEquals("sub-1", created.getGoogleId());
        assertEquals("GOOGLE", created.getAuthProvider());
        assertTrue(Boolean.TRUE.equals(created.getEmailVerified()));
        assertFalse(created.isHasPassword());
        assertNotNull(created.getPassword());
    }

    @Test
    void findOrCreateGoogleUserCapturesProfilePictureWithoutOverwritingUploadedAvatar() {
        User existing = new User("alice", "alice@gmail.com", "encoded");
        existing.setId(9L);
        existing.setProfileImageUrl("/uploads/avatars/custom.png");
        when(userRepository.findByGoogleId("sub-2")).thenReturn(Optional.of(existing));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        User updatedExisting = userService.findOrCreateGoogleUser(
                "sub-2", "alice@gmail.com", "Alice", "https://lh3.googleusercontent.com/photo.jpg");
        assertEquals("/uploads/avatars/custom.png", updatedExisting.getProfileImageUrl());

        when(userRepository.findByGoogleId("sub-3")).thenReturn(Optional.empty());
        when(userRepository.findByEmailIgnoreCase("bob@gmail.com")).thenReturn(Optional.empty());
        when(userRepository.existsByUsername("bob")).thenReturn(false);

        User createdWithPhoto = userService.findOrCreateGoogleUser(
                "sub-3", "bob@gmail.com", "Bob", "https://lh3.googleusercontent.com/bob.jpg");
        assertEquals("https://lh3.googleusercontent.com/bob.jpg", createdWithPhoto.getProfileImageUrl());
    }

    @Test
    void setPasswordEnablesEmailPasswordLoginForGoogleAndOtpUsers() {
        User googleUser = new User("alice", "alice@gmail.com", "random-placeholder");
        googleUser.setId(21L);
        googleUser.setAuthProvider("GOOGLE");
        googleUser.setHasPassword(false);

        when(userRepository.findById(21L)).thenReturn(Optional.of(googleUser));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        User updated = userService.setPassword(21L, "MyNewPass1", "MyNewPass1");
        assertTrue(updated.isHasPassword());

        when(userRepository.findByEmailIgnoreCase("Alice@Gmail.com")).thenReturn(Optional.of(updated));
        User loggedInByEmail = userService.login("Alice@Gmail.com", "MyNewPass1");
        assertNotNull(loggedInByEmail);
        assertEquals(21L, loggedInByEmail.getId());

        assertNull(userService.login("alice@gmail.com", "WrongPass"));
    }

    @Test
    void findOrCreateEmailOtpUserLinksExistingEmailWithoutDuplicates() {
        User existingGoogle = new User("alice", "alice@gmail.com", "placeholder");
        existingGoogle.setId(30L);
        existingGoogle.setAuthProvider("GOOGLE");
        existingGoogle.setHasPassword(false);

        when(userRepository.findByEmailIgnoreCase("alice@gmail.com")).thenReturn(Optional.of(existingGoogle));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        User linked = userService.findOrCreateEmailOtpUser("Alice@Gmail.com", "Alice Updated");
        assertEquals(30L, linked.getId());
        assertEquals("GOOGLE", linked.getAuthProvider());
        assertEquals("Alice Updated", linked.getFullName());
        assertTrue(Boolean.TRUE.equals(linked.getEmailVerified()));
        assertFalse(linked.isHasPassword());

        when(userRepository.findByEmailIgnoreCase("newotp@gmail.com")).thenReturn(Optional.empty());
        when(userRepository.existsByUsername("newotp")).thenReturn(false);

        User created = userService.findOrCreateEmailOtpUser("newotp@gmail.com", "New Otp");
        assertEquals("EMAIL_OTP", created.getAuthProvider());
        assertFalse(created.isHasPassword());
        assertTrue(Boolean.TRUE.equals(created.getEmailVerified()));
    }
}
