package com.flowsuite.service;

import com.flowsuite.dto.CreateCustomerRequest;
import com.flowsuite.dto.CustomerResponse;
import com.flowsuite.dto.UpdateCustomerRequest;
import com.flowsuite.entity.Customer;
import com.flowsuite.entity.Organization;
import com.flowsuite.entity.User;
import com.flowsuite.enums.CustomerStatus;
import com.flowsuite.enums.Role;
import com.flowsuite.enums.SubscriptionPlan;
import com.flowsuite.exception.DuplicateResourceException;
import com.flowsuite.exception.ResourceNotFoundException;
import com.flowsuite.repository.CustomerRepository;
import com.flowsuite.repository.OrganizationRepository;
import com.flowsuite.repository.UserRepository;
import com.flowsuite.security.UserPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CustomerServiceTest {

    @Mock
    private CustomerRepository customerRepository;
    @Mock
    private OrganizationRepository organizationRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private AuditLogService auditLogService;

    @InjectMocks
    private CustomerService customerService;

    private Organization org;
    private User manager;

    @BeforeEach
    void setUp() {
        org = Organization.builder()
                .id(1L)
                .name("Acme")
                .slug("acme")
                .plan(SubscriptionPlan.FREE)
                .active(true)
                .build();

        manager = User.builder()
                .id(10L)
                .organization(org)
                .fullName("Manager One")
                .email("manager@acme.com")
                .passwordHash("hash")
                .role(Role.MANAGER)
                .active(true)
                .build();

        UserPrincipal principal = UserPrincipal.from(manager);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities())
        );
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void createCustomerNormalizesEmailAndDefaultsToActive() {
        CreateCustomerRequest request = new CreateCustomerRequest(
                "  Jane Client  ",
                "Jane@Client.IO",
                "  +91-9876543210  ",
                "  Client Co  ",
                null,
                "  Key account  "
        );

        when(customerRepository.existsByOrganizationIdAndEmailIgnoreCase(1L, "jane@client.io")).thenReturn(false);
        when(organizationRepository.findById(1L)).thenReturn(Optional.of(org));
        when(userRepository.findByIdAndOrganizationId(10L, 1L)).thenReturn(Optional.of(manager));
        when(customerRepository.save(any(Customer.class))).thenAnswer(invocation -> {
            Customer saved = invocation.getArgument(0);
            saved.setId(50L);
            return saved;
        });

        CustomerResponse response = customerService.createCustomer(request);

        assertThat(response.id()).isEqualTo(50L);
        assertThat(response.organizationId()).isEqualTo(1L);
        assertThat(response.name()).isEqualTo("Jane Client");
        assertThat(response.email()).isEqualTo("jane@client.io");
        assertThat(response.status()).isEqualTo(CustomerStatus.ACTIVE);
    }

    @Test
    void createCustomerRejectsDuplicateEmailInSameOrganization() {
        when(customerRepository.existsByOrganizationIdAndEmailIgnoreCase(1L, "dup@client.io")).thenReturn(true);

        CreateCustomerRequest request = new CreateCustomerRequest("Dup", "dup@client.io", null, null, null, null);

        assertThatThrownBy(() -> customerService.createCustomer(request))
                .isInstanceOf(DuplicateResourceException.class);
    }

    @Test
    void updateCustomerRejectsEmailOwnedByAnotherCustomerInOrg() {
        Customer existing = Customer.builder()
                .id(5L)
                .organization(org)
                .name("Old")
                .email("old@client.io")
                .status(CustomerStatus.LEAD)
                .createdBy(manager)
                .build();
        when(customerRepository.findByIdAndOrganizationId(5L, 1L)).thenReturn(Optional.of(existing));
        when(customerRepository.existsByOrganizationIdAndEmailIgnoreCaseAndIdNot(1L, "taken@client.io", 5L))
                .thenReturn(true);

        UpdateCustomerRequest request = new UpdateCustomerRequest(
                "Old", "taken@client.io", null, null, CustomerStatus.ACTIVE, null
        );

        assertThatThrownBy(() -> customerService.updateCustomer(5L, request))
                .isInstanceOf(DuplicateResourceException.class);
    }

    @Test
    void getCustomerThrowsNotFoundForCrossTenantId() {
        when(customerRepository.findByIdAndOrganizationId(99L, 1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> customerService.getCustomer(99L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void deleteCustomerDeletesTenantScopedCustomer() {
        Customer existing = Customer.builder()
                .id(5L)
                .organization(org)
                .name("To Delete")
                .email("del@client.io")
                .status(CustomerStatus.INACTIVE)
                .createdBy(manager)
                .build();
        when(customerRepository.findByIdAndOrganizationId(5L, 1L)).thenReturn(Optional.of(existing));

        customerService.deleteCustomer(5L);

        verify(customerRepository).delete(existing);
    }
}
