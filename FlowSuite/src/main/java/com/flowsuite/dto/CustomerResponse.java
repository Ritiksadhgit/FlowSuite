package com.flowsuite.dto;

import com.flowsuite.entity.Customer;
import com.flowsuite.enums.CustomerStatus;

import java.time.Instant;

public record CustomerResponse(
        Long id,
        Long organizationId,
        String name,
        String email,
        String phone,
        String company,
        CustomerStatus status,
        String notes,
        Long createdById,
        String createdByName,
        Instant createdAt,
        Instant updatedAt
) {
    public static CustomerResponse from(Customer customer) {
        return new CustomerResponse(
                customer.getId(),
                customer.getOrganization().getId(),
                customer.getName(),
                customer.getEmail(),
                customer.getPhone(),
                customer.getCompany(),
                customer.getStatus(),
                customer.getNotes(),
                customer.getCreatedBy().getId(),
                customer.getCreatedBy().getFullName(),
                customer.getCreatedAt(),
                customer.getUpdatedAt()
        );
    }
}
