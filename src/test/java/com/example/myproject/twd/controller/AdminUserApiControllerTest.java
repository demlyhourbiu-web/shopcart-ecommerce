package com.example.myproject.twd.controller;

import com.example.myproject.twd.entity.User;
import com.example.myproject.twd.repository.CustomerRepository;
import com.example.myproject.twd.repository.ShoppingCartItemRepository;
import com.example.myproject.twd.repository.ShoppingCartRepository;
import com.example.myproject.twd.repository.UserRepository;
import com.example.myproject.twd.service.ApiAccess;
import com.example.myproject.twd.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(AdminUserApiController.class)
@TestPropertySource(properties = "app.upload-dir=${java.io.tmpdir}/twd-admin-user-test-uploads")
class AdminUserApiControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private UserService userService;

    @MockitoBean
    private CustomerRepository customerRepository;

    @MockitoBean
    private ShoppingCartRepository cartRepository;

    @MockitoBean
    private ShoppingCartItemRepository cartItemRepository;

    @MockitoBean
    private ApiAccess apiAccess;

    @Test
    void adminCannotDeleteOwnAccount() throws Exception {
        User self = new User("deesy@gmail.com", "deesy@gmail.com", "encoded");
        self.setId(2L);
        self.setRole("ADMIN");
        when(userRepository.findById(2L)).thenReturn(Optional.of(self));

        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userId", 2L);
        session.setAttribute("username", "deesy@gmail.com");

        mockMvc.perform(delete("/api/admin/users/2").session(session))
                .andExpect(status().isConflict());

        verify(userRepository, never()).delete(any());
    }

    @Test
    void adminCanDeleteAnotherUserAccount() throws Exception {
        User other = new User("buyer", "buyer@example.com", "encoded");
        other.setId(5L);
        other.setRole("ROLE_USER");
        when(userRepository.findById(5L)).thenReturn(Optional.of(other));
        when(cartRepository.findByUserId(5L)).thenReturn(Optional.empty());
        when(customerRepository.findByEmailIgnoreCase("buyer@example.com")).thenReturn(Optional.empty());

        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userId", 2L);
        session.setAttribute("username", "deesy@gmail.com");

        mockMvc.perform(delete("/api/admin/users/5").session(session))
                .andExpect(status().isNoContent());

        verify(userRepository).delete(other);
    }

    @Test
    void adminCanPromoteUserToAdminAndCannotDemoteSelf() throws Exception {
        User customer = new User("buyer", "buyer@example.com", "encoded");
        customer.setId(5L);
        customer.setRole("ROLE_USER");
        when(userRepository.findById(5L)).thenReturn(Optional.of(customer));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        User self = new User("deesy@gmail.com", "deesy@gmail.com", "encoded");
        self.setId(2L);
        self.setRole("ROLE_ADMIN");
        when(userRepository.findById(2L)).thenReturn(Optional.of(self));

        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userId", 2L);
        session.setAttribute("username", "deesy@gmail.com");

        mockMvc.perform(put("/api/admin/users/5/role")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"ROLE_ADMIN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ROLE_ADMIN"));

        mockMvc.perform(put("/api/admin/users/2/role")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"ROLE_USER\"}"))
                .andExpect(status().isConflict());
    }
}
