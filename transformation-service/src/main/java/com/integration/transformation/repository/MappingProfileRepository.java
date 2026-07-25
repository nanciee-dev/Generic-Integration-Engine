package com.integration.transformation.repository;

import com.integration.transformation.model.MappingProfile;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MappingProfileRepository extends JpaRepository<MappingProfile, String> {
}
