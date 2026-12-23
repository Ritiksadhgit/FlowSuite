package com.flowsuite.repository;

import com.flowsuite.entity.User;
import com.flowsuite.enums.Role;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    boolean existsByEmailIgnoreCase(String email);

    @Query("SELECT u FROM User u JOIN FETCH u.organization WHERE LOWER(u.email) = LOWER(:email)")
    Optional<User> findByEmailWithOrganization(@Param("email") String email);

    @Query("SELECT u FROM User u JOIN FETCH u.organization WHERE u.id = :id AND u.organization.id = :organizationId")
    Optional<User> findByIdAndOrganizationId(@Param("id") Long id, @Param("organizationId") Long organizationId);

    List<User> findAllByOrganizationId(Long organizationId);

    @EntityGraph(attributePaths = {"organization"})
    @Query("""
            SELECT u FROM User u
            WHERE u.organization.id = :organizationId
              AND (:role IS NULL OR u.role = :role)
              AND (:active IS NULL OR u.active = :active)
              AND (:search IS NULL
                   OR LOWER(u.fullName) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(u.email) LIKE LOWER(CONCAT('%', :search, '%')))
            """)
    Page<User> findAllByOrganizationIdWithFilters(
            @Param("organizationId") Long organizationId,
            @Param("role") Role role,
            @Param("active") Boolean active,
            @Param("search") String search,
            Pageable pageable
    );

    long countByOrganizationIdAndActiveTrue(Long organizationId);

    long countByOrganizationId(Long organizationId);
}
