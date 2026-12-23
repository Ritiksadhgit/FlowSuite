package com.flowsuite.repository;

import com.flowsuite.entity.Task;
import com.flowsuite.enums.TaskPriority;
import com.flowsuite.enums.TaskStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface TaskRepository extends JpaRepository<Task, Long> {

    @Query("""
            SELECT t FROM Task t
            JOIN FETCH t.organization
            JOIN FETCH t.project
            JOIN FETCH t.createdBy
            LEFT JOIN FETCH t.assignee
            WHERE t.id = :id AND t.organization.id = :organizationId
            """)
    Optional<Task> findByIdAndOrganizationId(@Param("id") Long id, @Param("organizationId") Long organizationId);

    @EntityGraph(attributePaths = {"organization", "project", "createdBy", "assignee"})
    @Query("""
            SELECT t FROM Task t
            WHERE t.organization.id = :organizationId
              AND (:projectId IS NULL OR t.project.id = :projectId)
              AND (:status IS NULL OR t.status = :status)
              AND (:priority IS NULL OR t.priority = :priority)
              AND (:assigneeId IS NULL OR t.assignee.id = :assigneeId)
              AND (:search IS NULL OR LOWER(t.title) LIKE LOWER(CONCAT('%', :search, '%')))
            """)
    Page<Task> findAllByOrganizationIdWithFilters(
            @Param("organizationId") Long organizationId,
            @Param("projectId") Long projectId,
            @Param("status") TaskStatus status,
            @Param("priority") TaskPriority priority,
            @Param("assigneeId") Long assigneeId,
            @Param("search") String search,
            Pageable pageable
    );

    long countByOrganizationIdAndProjectId(Long organizationId, Long projectId);

    @Query("SELECT t.status, COUNT(t.id) FROM Task t WHERE t.organization.id = :organizationId GROUP BY t.status")
    List<Object[]> countByOrganizationIdGroupByStatus(@Param("organizationId") Long organizationId);

    @Query("""
            SELECT t.project.id, COUNT(t.id)
            FROM Task t
            WHERE t.organization.id = :organizationId AND t.project.id IN :projectIds
            GROUP BY t.project.id
            """)
    List<Object[]> countByOrganizationIdAndProjectIds(
            @Param("organizationId") Long organizationId,
            @Param("projectIds") Collection<Long> projectIds
    );

    @Modifying
    @Query("DELETE FROM Task t WHERE t.organization.id = :organizationId AND t.project.id = :projectId")
    int deleteAllByOrganizationIdAndProjectId(
            @Param("organizationId") Long organizationId,
            @Param("projectId") Long projectId
    );
}
