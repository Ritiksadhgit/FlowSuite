package com.flowsuite.service;

import com.flowsuite.dto.CreateCustomerRequest;
import com.flowsuite.dto.CustomerResponse;
import com.flowsuite.dto.PagedResponse;
import com.flowsuite.dto.UpdateCustomerRequest;
import com.flowsuite.entity.Customer;
import com.flowsuite.entity.Organization;
import com.flowsuite.entity.User;
import com.flowsuite.enums.AuditAction;
import com.flowsuite.enums.AuditEntityType;
import com.flowsuite.enums.CustomerStatus;
import com.flowsuite.exception.DuplicateResourceException;
import com.flowsuite.exception.ResourceNotFoundException;
import com.flowsuite.repository.CustomerRepository;
import com.flowsuite.repository.OrganizationRepository;
import com.flowsuite.repository.UserRepository;
import com.flowsuite.security.TenantContext;
import com.flowsuite.util.SortValidationUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.Locale;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class CustomerService {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "id", "name", "email", "company", "status", "createdAt", "updatedAt"
    );

    private final CustomerRepository customerRepository;
    private final OrganizationRepository organizationRepository;
    private final UserRepository userRepository;
    private final AuditLogService auditLogService;

    @Transactional
    public CustomerResponse createCustomer(CreateCustomerRequest request) {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        Long currentUserId = TenantContext.getCurrentUserId();

        String normalizedEmail = normalizeEmail(request.email());
        if (customerRepository.existsByOrganizationIdAndEmailIgnoreCase(organizationId, normalizedEmail)) {
            throw new DuplicateResourceException("A customer with this email already exists in this workspace");
        }

        Organization organization = organizationRepository.findById(organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));
        User creator = userRepository.findByIdAndOrganizationId(currentUserId, organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        Customer customer = Customer.builder()
                .organization(organization)
                .name(request.name().trim())
                .email(normalizedEmail)
                .phone(trimToNull(request.phone()))
                .company(trimToNull(request.company()))
                .status(request.status() != null ? request.status() : CustomerStatus.ACTIVE)
                .notes(trimToNull(request.notes()))
                .createdBy(creator)
                .build();

        Customer saved = customerRepository.save(customer);
        auditLogService.recordCurrentActorEvent(
                AuditAction.CUSTOMER_CREATED,
                AuditEntityType.CUSTOMER,
                saved.getId(),
                "Created customer '" + saved.getName() + "' (" + saved.getEmail() + ")"
        );
        log.info("Created customerId={} organizationId={}", saved.getId(), organizationId);
        return CustomerResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public PagedResponse<CustomerResponse> getCustomers(CustomerStatus status, String search, Pageable pageable) {
        SortValidationUtil.validateSort(pageable, ALLOWED_SORT_FIELDS);
        Long organizationId = TenantContext.getCurrentOrganizationId();

        Page<Customer> page = customerRepository.findAllByOrganizationIdWithFilters(
                organizationId,
                status,
                trimToNull(search),
                pageable
        );
        return PagedResponse.from(page.map(CustomerResponse::from));
    }

    @Transactional(readOnly = true)
    public CustomerResponse getCustomer(Long customerId) {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        Customer customer = customerRepository.findByIdAndOrganizationId(customerId, organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found"));
        return CustomerResponse.from(customer);
    }

    @Transactional
    public CustomerResponse updateCustomer(Long customerId, UpdateCustomerRequest request) {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        Customer customer = customerRepository.findByIdAndOrganizationId(customerId, organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found"));

        String normalizedEmail = normalizeEmail(request.email());
        if (customerRepository.existsByOrganizationIdAndEmailIgnoreCaseAndIdNot(organizationId, normalizedEmail, customerId)) {
            throw new DuplicateResourceException("A customer with this email already exists in this workspace");
        }

        customer.setName(request.name().trim());
        customer.setEmail(normalizedEmail);
        customer.setPhone(trimToNull(request.phone()));
        customer.setCompany(trimToNull(request.company()));
        if (request.status() != null) {
            customer.setStatus(request.status());
        }
        customer.setNotes(trimToNull(request.notes()));

        Customer saved = customerRepository.save(customer);
        auditLogService.recordCurrentActorEvent(
                AuditAction.CUSTOMER_UPDATED,
                AuditEntityType.CUSTOMER,
                saved.getId(),
                "Updated customer '" + saved.getName() + "' (" + saved.getEmail() + ")"
        );
        return CustomerResponse.from(saved);
    }

    @Transactional
    public void deleteCustomer(Long customerId) {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        Customer customer = customerRepository.findByIdAndOrganizationId(customerId, organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found"));
        String email = customer.getEmail();
        customerRepository.delete(customer);
        auditLogService.recordCurrentActorEvent(
                AuditAction.CUSTOMER_DELETED,
                AuditEntityType.CUSTOMER,
                customerId,
                "Deleted customer '" + email + "'"
        );
        log.info("Deleted customerId={} organizationId={}", customerId, organizationId);
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
