package com.flowsuite.dto;

import jakarta.validation.constraints.NotNull;

public record UpdateMemberStatusRequest(
        @NotNull(message = "Active flag is required")
        Boolean active
) {
}
