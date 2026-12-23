package com.flowsuite.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record MessageResponse(
        String message,
        String resetToken
) {
    public MessageResponse(String message) {
        this(message, null);
    }
}
