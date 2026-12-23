package com.flowsuite.repository;

import com.flowsuite.entity.Customer;
import com.flowsuite.enums.CustomerStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface CustomerRepository extends JpaRepository<Customer, Long> {

    @Query("""
            SELECT c FROM Customer c
            JOIN FETCH c.organization
            JOIN FETCH c.createdBy
            WHERE c.id = :id AND c.organization.id = :organizationId
            """)
    Optional<Customer> findByIdAndOrganizationId(@Param("id") Long id, @Param("organizationId") Long organizationId);

    @EntityGraph(attributePaths = {"organization", "createdBy"})
    @Query("""
            SELECT c FROM Customer c
            WHERE c.organization.id = :organizationId
              AND (:status IS NULL OR c.status = :status)
              AND (:search IS NULL
                   OR LOWER(c.name) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(c.email) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(c.company) LIKE LOWER(CONCAT('%', :search, '%')))
            """)
    Page<Customer> findAllByOrganizationIdWithFilters(
            @Param("organizationId") Long organizationId,
            @Param("status") CustomerStatus status,
            @Param("search") String search,
            Pageable pageable
    );

    boolean existsByOrganizationIdAndEmailIgnoreCase(Long organizationId, String email);

    boolean existsByOrganizationIdAndEmailIgnoreCaseAndIdNot(Long organizationId, String email, Long id);
}
