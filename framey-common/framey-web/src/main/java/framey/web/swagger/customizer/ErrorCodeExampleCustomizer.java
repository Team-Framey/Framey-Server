package framey.web.swagger.customizer;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.method.HandlerMethod;

import framey.web.exception.CommonErrorCode;
import framey.web.exception.ErrorHttpStatus;
import framey.web.response.ErrorCode;
import framey.web.response.ErrorResponse;
import framey.web.response.ErrorType;
import framey.web.swagger.ApiErrorExample;
import framey.web.swagger.annotation.ApiErrorCodeExample;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.examples.Example;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;

public class ErrorCodeExampleCustomizer implements OperationCustomizer {

    private static final String APPLICATION_JSON = "application/json";
    private static final String ERROR_RESPONSE_DESCRIPTION = "Error Response";
    private static final String ENUM_TYPE_REQUIRED_MESSAGE = "ErrorCode 구현체는 enum 타입이어야 합니다. type=%s";
    private static final String UNKNOWN_INCLUDE_MESSAGE = "include에 존재하지 않는 오류 코드 이름이 있습니다. names=%s, types=%s";

    @Override
    public Operation customize(final Operation operation, final HandlerMethod handlerMethod) {
        findAnnotations(handlerMethod).stream()
                .map(this::selectErrorCodes)
                .flatMap(List::stream)
                .map(this::createErrorExample)
                .forEach(errorExample -> addErrorExample(operation, errorExample));

        return operation;
    }

    private Set<ApiErrorCodeExample> findAnnotations(final HandlerMethod handlerMethod) {
        return AnnotatedElementUtils.findMergedRepeatableAnnotations(
                handlerMethod.getMethod(),
                ApiErrorCodeExample.class
        );
    }

    private List<ErrorCode> selectErrorCodes(final ApiErrorCodeExample annotation) {
        final List<ErrorCode> errorCodes = Arrays.stream(annotation.value())
                .map(this::getErrorCodes)
                .flatMap(List::stream)
                .toList();
        final Set<String> includes = new LinkedHashSet<>(Arrays.asList(annotation.include()));

        if (includes.isEmpty()) {
            return errorCodes;
        }

        validateIncludes(annotation, errorCodes, includes);

        return errorCodes.stream()
                .filter(errorCode -> includes.contains(getEnumName(errorCode)))
                .toList();
    }

    private void validateIncludes(
            final ApiErrorCodeExample annotation,
            final List<ErrorCode> errorCodes,
            final Set<String> includes
    ) {
        final List<String> names = errorCodes.stream()
                .map(this::getEnumName)
                .toList();
        final List<String> unknownNames = includes.stream()
                .filter(include -> !names.contains(include))
                .toList();

        if (!unknownNames.isEmpty()) {
            final List<String> types = Arrays.stream(annotation.value())
                    .map(Class::getName)
                    .toList();
            throw new IllegalArgumentException(UNKNOWN_INCLUDE_MESSAGE.formatted(unknownNames, types));
        }
    }

    private List<ErrorCode> getErrorCodes(final Class<? extends ErrorCode> type) {
        if (!type.isEnum()) {
            throw new IllegalArgumentException(ENUM_TYPE_REQUIRED_MESSAGE.formatted(type.getName()));
        }

        return List.of(type.getEnumConstants());
    }

    private String getEnumName(final ErrorCode errorCode) {
        return ((Enum<?>)errorCode).name();
    }

    private ApiErrorExample createErrorExample(final ErrorCode errorCode) {
        final ErrorCode responseCode = errorCode.getType() == ErrorType.INTERNAL_SERVER_ERROR
                ? CommonErrorCode.INTERNAL_SERVER_ERROR
                : errorCode;

        return new ApiErrorExample(
                ErrorHttpStatus.from(responseCode.getType()).value(),
                getEnumName(responseCode) + "_" + responseCode.getValue(),
                new Example().value(ErrorResponse.of(responseCode))
        );
    }

    private void addErrorExample(final Operation operation, final ApiErrorExample errorExample) {
        final ApiResponse response = getOrCreateResponse(operation, errorExample.status());
        final MediaType mediaType = getOrCreateJsonMediaType(response);

        if (mediaType.getExamples() == null) {
            mediaType.setExamples(new LinkedHashMap<>());
        }

        mediaType.getExamples().putIfAbsent(errorExample.name(), errorExample.example());
    }

    private ApiResponse getOrCreateResponse(final Operation operation, final int status) {
        if (operation.getResponses() == null) {
            operation.setResponses(new ApiResponses());
        }

        return operation.getResponses().computeIfAbsent(
                String.valueOf(status),
                key -> new ApiResponse().description(ERROR_RESPONSE_DESCRIPTION)
        );
    }

    private MediaType getOrCreateJsonMediaType(final ApiResponse response) {
        if (response.getContent() == null) {
            response.setContent(new Content());
        }

        return response.getContent().computeIfAbsent(APPLICATION_JSON, key -> new MediaType());
    }
}
