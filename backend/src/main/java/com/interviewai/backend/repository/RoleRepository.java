// Account services use the role catalog during registration and administration.
package com.interviewai.backend.repository;

import com.interviewai.backend.model.entity.Role;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

// Reads stored role definitions by name.
public interface RoleRepository extends JpaRepository<Role, Integer> {

    // The caller selects the candidate role or verifies an explicit role assignment.
    Optional<Role> findByName(String name);

    // The administration list shows roles in a stable alphabetical order.
    List<Role> findAllByOrderByNameAsc();
}
