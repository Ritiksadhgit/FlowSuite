package com.flowsuite.dto;

import com.flowsuite.entity.Task;
import com.flowsuite.enums.TaskPriority;
import com.flowsuite.enums.TaskStatus;

import java.time.Instant;
import java.time.LocalDate;

public record TaskResponse(
        Long id,
        Long organizationId,
        Long projectId,
        String projectName,
        String projectCode,
        String title,
        String description,
        TaskStatus status,
        TaskPriority priority,
        Long assigneeId,
        String assigneeName,
        Long createdById,
        String createdByName,
        LocalDate dueDate,
        Instant createdAt,
        Instant updatedAt
) {
    public static TaskResponse from(Task task) {
        return new TaskResponse(
                task.getId(),
                task.getOrganization().getId(),
                task.getProject().getId(),
                task.getProject().getName(),
                task.getProject().getCode(),
                task.getTitle(),
                task.getDescription(),
                task.getStatus(),
                task.getPriority(),
                task.getAssignee() != null ? task.getAssignee().getId() : null,
                task.getAssignee() != null ? task.getAssignee().getFullName() : null,
                task.getCreatedBy().getId(),
                task.getCreatedBy().getFullName(),
                task.getDueDate(),
                task.getCreatedAt(),
                task.getUpdatedAt()
        );
    }
}
