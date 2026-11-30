package com.rumi.billing.infrastructure.persistence;

import com.rumi.billing.domain.model.BuildingDirectoryEntry;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "building_directory")
public class BuildingDirectoryJpaEntity {

    @Id
    @Column(name = "building_id")
    private UUID buildingId;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "administrator_id", nullable = false)
    private UUID administratorId;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected BuildingDirectoryJpaEntity() {
    }

    BuildingDirectoryJpaEntity(BuildingDirectoryEntry entry) {
        this.buildingId = entry.buildingId();
        this.name = entry.name();
        this.administratorId = entry.administratorId();
        this.updatedAt = entry.updatedAt();
    }

    BuildingDirectoryEntry toDomain() {
        return new BuildingDirectoryEntry(buildingId, name, administratorId, updatedAt);
    }
}
