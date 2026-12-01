package com.rumi.billing.infrastructure.web;

import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Documents the platform identity headers that the gateway derives from the bearer token. */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Parameter(name = "X-User-Id", in = ParameterIn.HEADER, required = true,
        description = "Platform staff user id, set by the API gateway from the token",
        example = "7d3c5b1e-2f4a-4c8e-9b6d-1a2b3c4d5e6f")
@Parameter(name = "X-Role", in = ParameterIn.HEADER, required = true,
        description = "Platform role set by the API gateway from the token", example = "PLATFORM_ADMIN")
public @interface PlatformGatewayHeaders {
}
