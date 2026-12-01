package com.interviewai.backend.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

// A named capability that can be granted through a role.
@Entity
@Table(name = "permissions")
public class Permission {

    // Role links reference the generated permission identifier.
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    // The name is passed unchanged to Spring Security as an authority.
    @Column(name = "name", length = 50, nullable = false)
    private String name;

    // This provides a label for the capability separate from its identifier.
    @Column(name = "description", columnDefinition = "text")
    private String description;

    protected Permission() {}
}
