package framey.web.swagger;

import framey.web.exception.CommonErrorCode;
import framey.web.exception.AuthenticationRequiredException;
import framey.web.exception.BusinessException;
import framey.web.exception.InternalException;
import framey.web.exception.InvalidStateException;
import framey.web.exception.ServiceUnavailableException;
import framey.web.response.ErrorCode;
import framey.web.swagger.annotation.ApiErrorCodeExample;
import framey.web.swagger.annotation.PublicApi;

import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.examples.Example;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.http.HttpStatus;
import org.springframework.web.method.HandlerMethod;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

public class ErrorCodeExampleCustomizer implements OperationCustomizer {

    private static final String APPLICATION_JSON = "application/json";
    private static final String ENUM_TYPE_REQUIRED_MESSAGE = "ErrorCode 구현체는 enum 타입이어야 합니다.";

    @Override
    public Operation customize(
            Operation operation,
            HandlerMethod handlerMethod
    ) {
        handlePublicApi(operation, handlerMethod);
        handleErrorCodeExamples(operation, handlerMethod);

        return operation;
    }

    private void handlePublicApi(
            Operation operation,
            HandlerMethod handlerMethod
    ) {
        boolean publicMethod =
                handlerMethod.hasMethodAnnotation(PublicApi.class);

        boolean publicController =
                handlerMethod.getBeanType().isAnnotationPresent(PublicApi.class);

        if (publicMethod || publicController) {
            operation.setSecurity(new ArrayList<>());
        }
    }

    private void handleErrorCodeExamples(
            Operation operation,
            HandlerMethod handlerMethod
    ) {
        Set<ApiErrorCodeExample> annotations = AnnotatedElementUtils.findMergedRepeatableAnnotations(
                handlerMethod.getMethod(), ApiErrorCodeExample.class
        );

        if (annotations.isEmpty()) {
            return;
        }

        List<ExampleHolder> exampleHolders = annotations.stream()
                .flatMap(annotation -> {
                    Set<String> includes = Set.of(annotation.include());
                    return Arrays.stream(annotation.value())
                            .flatMap(type -> getErrorCodes(type).stream())
                            .filter(errorCode -> includes.isEmpty() || includes.contains(getEnumName(errorCode)))
                            .map(errorCode -> createExampleHolder(errorCode, annotation.exception()));
                })
                .toList();

        Map<Integer, List<ExampleHolder>> examplesByStatus =
                exampleHolders.stream()
                        .collect(
                                Collectors.groupingBy(
                                        ExampleHolder::getStatus
                                )
                        );

        ApiResponses responses = operation.getResponses();

        if (responses == null) {
            responses = new ApiResponses();
            operation.setResponses(responses);
        }

        addExamplesToResponses(responses, examplesByStatus);
    }

    private List<ErrorCode> getErrorCodes(
            Class<? extends ErrorCode> type
    ) {
        Object[] constants = type.getEnumConstants();

        if (constants == null) {
            throw new IllegalArgumentException(
                    ENUM_TYPE_REQUIRED_MESSAGE
                            + " type="
                            + type.getName()
            );
        }

        return Arrays.stream(constants)
                .map(ErrorCode.class::cast)
                .toList();
    }

    private String getEnumName(ErrorCode errorCode) {
        if (!(errorCode instanceof Enum<?> enumValue)) {
            throw new IllegalArgumentException(
                    ENUM_TYPE_REQUIRED_MESSAGE
            );
        }

        return enumValue.name();
    }

    private ExampleHolder createExampleHolder(
            ErrorCode errorCode,
            Class<? extends RuntimeException> exception
    ) {
        HttpStatus status = resolveStatus(errorCode, exception);
        ErrorCode responseCode = InternalException.class.isAssignableFrom(exception)
                ? CommonErrorCode.INTERNAL_SERVER_ERROR : errorCode;
        if (AuthenticationRequiredException.class.isAssignableFrom(exception)) {
            responseCode = CommonErrorCode.AUTHENTICATION_REQUIRED;
        }
        return ExampleHolder.builder()
                .name(getEnumName(responseCode) + "_" + responseCode.getValue())
                .status(status.value())
                .holder(createExample(responseCode))
                .build();
    }

    private HttpStatus resolveStatus(ErrorCode errorCode, Class<? extends RuntimeException> exception) {
        if (InternalException.class.isAssignableFrom(exception)) {
            return HttpStatus.INTERNAL_SERVER_ERROR;
        }
        if (InvalidStateException.class.isAssignableFrom(exception)) {
            return HttpStatus.CONFLICT;
        }
        if (ServiceUnavailableException.class.isAssignableFrom(exception)) {
            return HttpStatus.SERVICE_UNAVAILABLE;
        }
        if (AuthenticationRequiredException.class.isAssignableFrom(exception)) {
            return HttpStatus.UNAUTHORIZED;
        }
        if (!BusinessException.class.isAssignableFrom(exception)) {
            throw new IllegalArgumentException("지원하지 않는 예외 타입입니다. type=" + exception.getName());
        }
        if (errorCode instanceof CommonErrorCode commonErrorCode) {
            return switch (commonErrorCode) {
                case NOT_FOUND -> HttpStatus.NOT_FOUND;
                case METHOD_NOT_ALLOWED -> HttpStatus.METHOD_NOT_ALLOWED;
                case AUTHENTICATION_REQUIRED -> HttpStatus.UNAUTHORIZED;
                case INTERNAL_SERVER_ERROR -> HttpStatus.INTERNAL_SERVER_ERROR;
                case SERVICE_UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;
                case INVALID_REQUEST, INVALID_REQUEST_PARAMETER -> HttpStatus.BAD_REQUEST;
            };
        }

        return HttpStatus.BAD_REQUEST;
    }

    private Example createExample(ErrorCode errorCode) {
        Example example = new Example();

        example.setValue(
                framey.web.response.ApiResponse.fail(errorCode)
        );

        return example;
    }

    private void addExamplesToResponses(
            ApiResponses responses,
            Map<Integer, List<ExampleHolder>> examplesByStatus
    ) {
        examplesByStatus.forEach((status, exampleHolders) -> {
            String statusCode = String.valueOf(status);

            ApiResponse response =
                    responses.computeIfAbsent(
                            statusCode,
                            key -> new ApiResponse()
                                    .description("Error Response")
                    );

            if (response.getContent() == null) {
                response.setContent(new Content());
            }

            MediaType mediaType = response.getContent().get(APPLICATION_JSON);

            if (mediaType == null) {
                mediaType = new MediaType();
                response.getContent()
                        .addMediaType(APPLICATION_JSON, mediaType);
            }

            for (ExampleHolder exampleHolder : exampleHolders) {
                if (mediaType.getExamples() == null) {
                    mediaType.setExamples(new LinkedHashMap<>());
                }
                mediaType.getExamples().putIfAbsent(exampleHolder.getName(), exampleHolder.getHolder());
            }
        });
    }
}
