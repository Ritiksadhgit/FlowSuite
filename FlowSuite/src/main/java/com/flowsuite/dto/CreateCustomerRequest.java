package com.flowsuite.dto;

import com.flowsuite.enums.CustomerStatus;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateCustomerRequest(
        @NotBlank(message = "Customer name is required")
        @Size(min = 2, max = 150, message = "Customer name must be between 2 and 150 characters")
        String name,

        @NotBlank(message = "Customer email is required")
        @Email(message = "Customer email must be valid")
        @Size(max = 180, message = "Customer email must not exceed 180 characters")
        String email,

        @Size(max = 40, message = "Phone must not exceed 40 characters")
        String phone,

        @Size(max = 150, message = "Company name must not exceed 150 characters")
        String company,

        CustomerStatus status,

        @Size(max = 2000, message = "Notes must not exceed 2000 characters")
        String notes
) {
}
