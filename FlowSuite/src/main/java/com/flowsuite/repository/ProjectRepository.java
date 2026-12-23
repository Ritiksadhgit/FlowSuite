package com.flowsuite.repository;

import com.flowsuite.entity.Project;
import com.flowsuite.enums.ProjectStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ProjectRepository extends JpaRepository<Project, Long> {

    @Query("SELECT p FROM Project p JOIN FETCH p.organization JOIN FETCH p.createdBy WHERE p.id = :id AND p.organization.id = :organizationId")
    Optional<Project> findByIdAndOrganizationId(@Param("id") Long id, @Param("organizationId") Long organizationId);

    @EntityGraph(attributePaths = {"organization", "createdBy"})
    @Query("""
            SELECT p FROM Project p
            WHERE p.organization.id = :organizationId
              AND (:status IS NULL OR p.status = :status)
              AND (:search IS NULL
                   OR LOWER(p.name) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(p.code) LIKE LOWER(CONCAT('%', :search, '%')))
            """)
    Page<Project> findAllByOrganizationIdWithFilters(
            @Param("organizationId") Long organizationId,
            @Param("status") ProjectStatus status,
            @Param("search") String search,
            Pageable pageable
    );

    boolean existsByOrganizationIdAndCodeIgnoreCase(Long organizationId, String code);

    boolean existsByOrganizationIdAndCodeIgnoreCaseAndIdNot(Long organizationId, String code, Long id);

    long countByOrganizationId(Long organizationId);

    @Query("SELECT p.status, COUNT(p.id) FROM Project p WHERE p.organization.id = :organizationId GROUP BY p.status")
    List<Object[]> countByOrganizationIdGroupByStatus(@Param("organizationId") Long organizationId);
}
