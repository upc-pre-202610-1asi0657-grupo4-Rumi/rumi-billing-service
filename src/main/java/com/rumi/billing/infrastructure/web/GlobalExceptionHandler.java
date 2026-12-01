package com.rumi.billing.infrastructure.web;

import com.rumi.billing.application.BuildingAccessDeniedException;
import com.rumi.billing.application.BuildingAlreadySubscribedException;
import com.rumi.billing.application.CheckoutMismatchException;
import com.rumi.billing.application.PlanNotFoundException;
import com.rumi.billing.application.PlatformAdminRequiredException;
import com.rumi.billing.application.ProviderPaymentNotFoundException;
import com.rumi.billing.application.SubscriptionNotFoundException;
import com.rumi.billing.application.SubscriptionNotPayableException;
import com.rumi.billing.application.SubscriptionCorrectionConflictException;
import com.rumi.billing.domain.service.PaymentGatewayMisconfiguredException;
import com.rumi.billing.domain.service.PaymentGatewayUnavailableException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.util.Map;
import java.util.TreeMap;

/**
 * Maps every error of the REST API to an RFC 7807 problem detail. Rejected values are never echoed back.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    static final String CONFLICT_MESSAGE = "The request conflicts with the current state of the subscription.";

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException exception,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request
    ) {
        Map<String, String> errors = new TreeMap<>();
        for (FieldError fieldError : exception.getBindingResult().getFieldErrors()) {
            errors.putIfAbsent(fieldError.getField(), fieldError.getDefaultMessage());
        }
        ProblemDetail problem = exception.getBody();
        problem.setProperty("errors", errors);
        return handleExceptionInternal(exception, problem, headers, status, request);
    }

    @ExceptionHandler(InvalidWebhookSignatureException.class)
    public ProblemDetail handleInvalidWebhookSignature(InvalidWebhookSignatureException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, exception.getMessage());
    }

    @ExceptionHandler(MissingUserIdException.class)
    public ProblemDetail handleMissingUserId(MissingUserIdException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, exception.getMessage());
    }

    @ExceptionHandler(BuildingAccessDeniedException.class)
    public ProblemDetail handleBuildingAccessDenied(BuildingAccessDeniedException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, exception.getMessage());
    }

    @ExceptionHandler(NotAdministratorException.class)
    public ProblemDetail handleNotAdministrator(NotAdministratorException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, exception.getMessage());
    }

    @ExceptionHandler({NotPlatformActorException.class, PlatformAdminRequiredException.class})
    public ProblemDetail handlePlatformForbidden(RuntimeException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, exception.getMessage());
    }

    @ExceptionHandler({PlanNotFoundException.class, SubscriptionNotFoundException.class})
    public ProblemDetail handleNotFound(RuntimeException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, exception.getMessage());
    }

    @ExceptionHandler({BuildingAlreadySubscribedException.class, SubscriptionNotPayableException.class,
            SubscriptionCorrectionConflictException.class,
            CheckoutMismatchException.class})
    public ProblemDetail handleConflict(RuntimeException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
    }

    /**
     * The payment id came from the browser and the provider does not know it: the request is understood but cannot
     * be processed.
     */
    @ExceptionHandler(ProviderPaymentNotFoundException.class)
    public ProblemDetail handleProviderPaymentNotFound(ProviderPaymentNotFoundException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_ENTITY, exception.getMessage());
    }

    /** The provider did not answer: the frontend can try again. */
    @ExceptionHandler(PaymentGatewayUnavailableException.class)
    public ProblemDetail handleGatewayUnavailable(PaymentGatewayUnavailableException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                "The payment provider is not available. Try again in a moment.");
    }

    /** The provider refused the request of Billing; the details are in the log, never in the answer. */
    @ExceptionHandler(PaymentGatewayMisconfiguredException.class)
    public ProblemDetail handleGatewayMisconfigured(PaymentGatewayMisconfiguredException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY,
                "The payment provider refused the request. Contact the support team.");
    }

    /**
     * A unique index rejected a write that raced with another request. The database message is not shown.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail handleDataIntegrityViolation(DataIntegrityViolationException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, CONFLICT_MESSAGE);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ProblemDetail handleIllegalArgument(IllegalArgumentException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
    }
}
