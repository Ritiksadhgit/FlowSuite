package com.flowsuite.dto;

import com.flowsuite.entity.Project;
import com.flowsuite.enums.ProjectStatus;

import java.time.Instant;
import java.time.LocalDate;

public record ProjectResponse(
        Long id,
        Long organizationId,
        String name,
        String code,
        String description,
        ProjectStatus status,
        LocalDate startDate,
        LocalDate dueDate,
        Long createdById,
        String createdByName,
        long taskCount,
        Instant createdAt,
        Instant updatedAt
) {
    public static ProjectResponse from(Project project, long taskCount) {
        return new ProjectResponse(
                project.getId(),
                project.getOrganization().getId(),
                project.getName(),
                project.getCode(),
                project.getDescription(),
                project.getStatus(),
                project.getStartDate(),
                project.getDueDate(),
                project.getCreatedBy().getId(),
                project.getCreatedBy().getFullName(),
                taskCount,
                project.getCreatedAt(),
                project.getUpdatedAt()
        );
    }
}
