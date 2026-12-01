package com.rumi.billing.application;

/**
 * The building is not in the token of the administrator (X-Building-Id): it cannot choose a plan for it.
 */
public class BuildingAccessDeniedException extends RuntimeException {

    public static final String MESSAGE = "Only an administrator of the building can choose its plan.";

    public BuildingAccessDeniedException() {
        super(MESSAGE);
    }
}
