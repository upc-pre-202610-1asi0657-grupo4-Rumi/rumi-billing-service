package com.rumi.billing.infrastructure.persistence;

import com.rumi.billing.domain.model.BuildingDirectoryEntry;
import com.rumi.billing.domain.repository.BuildingDirectoryRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public class JpaBuildingDirectoryRepository implements BuildingDirectoryRepository {

    private final SpringDataBuildingDirectoryRepository springDataRepository;

    public JpaBuildingDirectoryRepository(SpringDataBuildingDirectoryRepository springDataRepository) {
        this.springDataRepository = springDataRepository;
    }

    @Override
    public Optional<BuildingDirectoryEntry> findById(UUID buildingId) {
        return springDataRepository.findById(buildingId).map(BuildingDirectoryJpaEntity::toDomain);
    }

    @Override
    public void save(BuildingDirectoryEntry entry) {
        springDataRepository.save(new BuildingDirectoryJpaEntity(entry));
    }
}
