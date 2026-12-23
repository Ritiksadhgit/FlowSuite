package com.flowsuite.dto;

import com.flowsuite.enums.TaskPriority;
import com.flowsuite.enums.TaskStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record CreateTaskRequest(
        Long projectId,

        @NotBlank(message = "Task title is required")
        @Size(min = 2, max = 200, message = "Task title must be between 2 and 200 characters")
        String title,

        @Size(max = 4000, message = "Description must not exceed 4000 characters")
        String description,

        TaskStatus status,

        TaskPriority priority,

        Long assigneeId,

        LocalDate dueDate
) {
}
