package com.rumi.billing.application;

import com.rumi.billing.domain.model.BuildingDirectoryEntry;
import com.rumi.billing.domain.repository.BuildingDirectoryRepository;
import com.rumi.billing.domain.repository.ProcessedEventRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Keeps the local directory of buildings (T10b) from the events of Building Management. Idempotent by eventId, and an
 * event older than what is stored is discarded (events may arrive out of order).
 */
@Service
public class BuildingDirectoryApplicationService {

    static final String BUILDING_REGISTERED = "BuildingRegistered";

    private final BuildingDirectoryRepository directory;
    private final ProcessedEventRepository processedEvents;
    private final Clock clock;

    public BuildingDirectoryApplicationService(BuildingDirectoryRepository directory,
                                               ProcessedEventRepository processedEvents, Clock clock) {
        this.directory = directory;
        this.processedEvents = processedEvents;
        this.clock = clock;
    }

    /**
     * Applies BuildingRegistered.
     *
     * @return false if the event had already been applied
     */
    @Transactional
    public boolean applyBuildingRegistered(UUID eventId, UUID buildingId, String name, UUID administratorId,
                                           Instant occurredAt) {
        if (processedEvents.isProcessed(eventId)) {
            return false;
        }
        Optional<BuildingDirectoryEntry> stored = directory.findById(buildingId);
        if (stored.isEmpty() || !stored.get().isNewerThan(occurredAt)) {
            directory.save(new BuildingDirectoryEntry(buildingId, name, administratorId, occurredAt));
        }
        processedEvents.markProcessed(eventId, BUILDING_REGISTERED, Timestamps.now(clock));
        return true;
    }
}
