package com.rumi.billing.infrastructure.web;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Binds the signed-in administrator as an {@code AdministratorContext}: {@code X-User-Id}, {@code X-Role} (it must be
 * ADMINISTRATOR, as for {@link CurrentAdministratorId}) and {@code X-Building-Id}, the comma-separated buildings of
 * the token that rumi-api-gateway forwards. A malformed building id is ignored.
 */
@Documented
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
public @interface CurrentAdministrator {

    String BUILDING_ID_HEADER = "X-Building-Id";
}
