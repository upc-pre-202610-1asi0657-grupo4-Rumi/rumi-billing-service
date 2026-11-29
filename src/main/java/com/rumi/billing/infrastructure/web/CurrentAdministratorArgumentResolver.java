package com.rumi.billing.infrastructure.web;

import com.rumi.billing.application.AdministratorContext;
import org.springframework.core.MethodParameter;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Resolves {@link CurrentAdministrator} parameters from {@code X-User-Id}, {@code X-Role} and {@code X-Building-Id}.
 */
public class CurrentAdministratorArgumentResolver implements HandlerMethodArgumentResolver {

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.hasParameterAnnotation(CurrentAdministrator.class)
                && AdministratorContext.class.equals(parameter.getParameterType());
    }

    @Override
    public AdministratorContext resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
                                                NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
        UUID userId = CurrentAdministratorIdArgumentResolver.userId(
                webRequest.getHeader(CurrentAdministratorId.USER_ID_HEADER));
        if (!CurrentAdministratorId.ADMINISTRATOR.equals(webRequest.getHeader(CurrentAdministratorId.ROLE_HEADER))) {
            throw new NotAdministratorException();
        }
        return new AdministratorContext(userId,
                buildingIds(webRequest.getHeader(CurrentAdministrator.BUILDING_ID_HEADER)));
    }

    private static Set<UUID> buildingIds(String header) {
        Set<UUID> buildings = new HashSet<>();
        if (header == null || header.isBlank()) {
            return buildings;
        }
        Arrays.stream(header.split(",")).map(String::trim).filter(value -> !value.isEmpty()).forEach(value -> {
            try {
                buildings.add(UUID.fromString(value));
            } catch (IllegalArgumentException malformed) {
                // a malformed id grants nothing
            }
        });
        return buildings;
    }
}
