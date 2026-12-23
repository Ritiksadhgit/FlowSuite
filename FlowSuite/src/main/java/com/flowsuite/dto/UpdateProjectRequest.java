package com.flowsuite.dto;

import com.flowsuite.enums.ProjectStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record UpdateProjectRequest(
        @NotBlank(message = "Project name is required")
        @Size(min = 2, max = 150, message = "Project name must be between 2 and 150 characters")
        String name,

        @NotBlank(message = "Project code is required")
        @Size(min = 2, max = 20, message = "Project code must be between 2 and 20 characters")
        @Pattern(regexp = "^[A-Za-z0-9_-]+$", message = "Project code may only contain letters, numbers, hyphens, and underscores")
        String code,

        @Size(max = 2000, message = "Description must not exceed 2000 characters")
        String description,

        ProjectStatus status,

        LocalDate startDate,

        LocalDate dueDate
) {
}
