package com.rumi.billing.acceptance;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * What a scenario remembers between steps: the users signed in through the gateway, the buildings by name and
 * the subscriptions chosen for them, the buildings each administrator manages and the last checkout.
 */
public class ScenarioState {

    private final Map<String, Map<String, String>> gatewayHeaders = new HashMap<>();
    private final Map<String, UUID> buildings = new HashMap<>();
    private final Map<String, List<UUID>> subscriptionsByBuilding = new HashMap<>();
    private final Map<String, Set<UUID>> administeredBuildings = new HashMap<>();
    private UUID subscriptionId;
    private String lastPaymentId;

    public void signIn(String name, String role) {
        gatewayHeaders.put(name, Map.of("X-User-Id", UUID.randomUUID().toString(), "X-Role", role));
        administeredBuildings.put(name, new LinkedHashSet<>());
    }

    /** The building is in the token of the user from now on (X-Building-Id), as after IAM links it. */
    public void administers(String name, String building) {
        headersOf(name);
        administeredBuildings.get(name).add(building(building));
    }

    public Map<String, String> headersOf(String name) {
        Map<String, String> headers = gatewayHeaders.get(name);
        if (headers == null) {
            throw new IllegalStateException(name + " is not signed in");
        }
        Map<String, String> withBuildings = new HashMap<>(headers);
        String buildingIds = administeredBuildings.get(name).stream().map(UUID::toString)
                .collect(Collectors.joining(","));
        if (!buildingIds.isEmpty()) {
            withBuildings.put("X-Building-Id", buildingIds);
        }
        return withBuildings;
    }

    public UUID building(String name) {
        return buildings.computeIfAbsent(name, ignored -> UUID.randomUUID());
    }

    public void subscriptionChosen(String building, UUID id) {
        subscriptionsByBuilding.computeIfAbsent(building, ignored -> new ArrayList<>()).add(id);
        subscriptionId = id;
    }

    public UUID firstSubscriptionOf(String building) {
        return subscriptionsByBuilding.get(building).get(0);
    }

    public UUID subscriptionId() {
        if (subscriptionId == null) {
            throw new IllegalStateException("No subscription was chosen in this scenario");
        }
        return subscriptionId;
    }

    public String lastPaymentId() {
        return lastPaymentId;
    }

    public void paymentIdReturned(String paymentId) {
        lastPaymentId = paymentId;
    }
}
