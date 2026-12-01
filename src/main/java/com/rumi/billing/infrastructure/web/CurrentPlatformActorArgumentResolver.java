package com.rumi.billing.infrastructure.web;

import com.rumi.billing.application.PlatformActor;
import com.rumi.billing.application.PlatformRole;
import org.springframework.core.MethodParameter;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import java.util.UUID;

/** Resolves the authenticated platform staff member from X-User-Id and X-Role. */
public class CurrentPlatformActorArgumentResolver implements HandlerMethodArgumentResolver {

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.hasParameterAnnotation(CurrentPlatformActor.class)
                && PlatformActor.class.equals(parameter.getParameterType());
    }

    @Override
    public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
                                  NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
        UUID userId = CurrentAdministratorIdArgumentResolver.userId(
                webRequest.getHeader(CurrentAdministratorId.USER_ID_HEADER));
        String role = webRequest.getHeader(CurrentAdministratorId.ROLE_HEADER);
        try {
            return new PlatformActor(userId, PlatformRole.valueOf(role));
        } catch (IllegalArgumentException | NullPointerException invalidRole) {
            throw new NotPlatformActorException();
        }
    }
}
