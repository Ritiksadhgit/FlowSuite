package com.flowsuite.dto;

import com.flowsuite.enums.ProjectStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateProjectStatusRequest(
        @NotNull(message = "Project status is required")
        ProjectStatus status
) {
}
