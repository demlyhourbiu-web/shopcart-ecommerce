package com.example.myproject.twd.controller;

import com.example.myproject.twd.entity.Customer;
import com.example.myproject.twd.repository.CustomerRepository;
import com.example.myproject.twd.service.ApiAccess;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/customers")
public class CustomerApiController {

    private final CustomerRepository customerRepository;
    private final ApiAccess apiAccess;

    public CustomerApiController(CustomerRepository customerRepository, ApiAccess apiAccess) {
        this.customerRepository = customerRepository;
        this.apiAccess = apiAccess;
    }

    @GetMapping
    public List<Customer> getAll(HttpSession session) {
        apiAccess.requireAdmin(session);
        return customerRepository.findAll();
    }

    @GetMapping("/{id}")
    public Customer getById(@PathVariable Long id, HttpSession session) {
        apiAccess.requireAdmin(session);
        return findCustomer(id);
    }

    @PostMapping
    public ResponseEntity<Customer> create(
            @Valid @RequestBody CustomerRequest request,
            HttpSession session) {
        apiAccess.requireAdmin(session);
        ensureEmailAvailable(request.email(), null);
        Customer customer = new Customer();
        apply(customer, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(customerRepository.save(customer));
    }

    @PutMapping("/{id}")
    public Customer update(
            @PathVariable Long id,
            @Valid @RequestBody CustomerRequest request,
            HttpSession session) {
        apiAccess.requireAdmin(session);
        Customer customer = findCustomer(id);
        ensureEmailAvailable(request.email(), id);
        apply(customer, request);
        return customerRepository.save(customer);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id, HttpSession session) {
        apiAccess.requireAdmin(session);
        customerRepository.delete(findCustomer(id));
        return ResponseEntity.noContent().build();
    }

    private Customer findCustomer(Long id) {
        return customerRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Customer not found"));
    }

    private void ensureEmailAvailable(String email, Long currentId) {
        boolean exists = currentId == null
                ? customerRepository.existsByEmailIgnoreCase(email.trim())
                : customerRepository.existsByEmailIgnoreCaseAndIdNot(email.trim(), currentId);
        if (exists) throw new ResponseStatusException(HttpStatus.CONFLICT, "Customer email already exists");
    }

    private void apply(Customer customer, CustomerRequest request) {
        customer.setFullName(request.fullName().trim());
        customer.setEmail(request.email().trim().toLowerCase());
        customer.setPhoneNumber(request.phoneNumber());
        customer.setAddress(request.address());
        customer.setCity(request.city());
    }

    public record CustomerRequest(
            @NotBlank @Size(max = 150) String fullName,
            @NotBlank @Email @Size(max = 150) String email,
            @Size(max = 50) String phoneNumber,
            @Size(max = 255) String address,
            @Size(max = 100) String city) {
    }
}
