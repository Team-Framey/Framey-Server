package framey.web.swagger;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.method.HandlerMethod;

import framey.web.exception.CommonErrorCode;
import framey.web.exception.ErrorHttpStatus;
import framey.web.response.ErrorCode;
import framey.web.response.ErrorType;
import framey.web.swagger.annotation.ApiErrorCodeExample;
import framey.web.swagger.annotation.PublicApi;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.examples.Example;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;

public class ErrorCodeExampleCustomizer implements OperationCustomizer {

    private static final String APPLICATION_JSON = "application/json";
    private static final String ENUM_TYPE_REQUIRED_MESSAGE = "ErrorCode 구현체는 enum 타입이어야 합니다.";

    @Override
    public Operation customize(Operation operation, HandlerMethod handlerMethod) {
        handlePublicApi(operation, handlerMethod);
        handleErrorCodeExamples(operation, handlerMethod);

        return operation;
    }

    private void handlePublicApi(Operation operation, HandlerMethod handlerMethod) {
        boolean publicMethod =
                handlerMethod.hasMethodAnnotation(PublicApi.class);

        boolean publicController =
                handlerMethod.getBeanType().isAnnotationPresent(PublicApi.class);

        if (publicMethod || publicController) {
            operation.setSecurity(new ArrayList<>());
        }
    }

    private void handleErrorCodeExamples(Operation operation, HandlerMethod handlerMethod) {
        Set<ApiErrorCodeExample> annotations = AnnotatedElementUtils.findMergedRepeatableAnnotations(
                handlerMethod.getMethod(), ApiErrorCodeExample.class
        );

        if (annotations.isEmpty()) {
            return;
        }

        List<ApiErrorExample> errorExamples = annotations.stream()
                .flatMap(annotation -> {
                    Set<String> includes = Set.of(annotation.include());
                    return Arrays.stream(annotation.value())
                            .flatMap(type -> getErrorCodes(type).stream())
                            .filter(errorCode -> includes.isEmpty() || includes.contains(getEnumName(errorCode)))
                            .map(this::createErrorExample);
                })
                .toList();

        Map<Integer, List<ApiErrorExample>> examplesByStatus =
                errorExamples.stream()
                        .collect(Collectors.groupingBy(ApiErrorExample::getStatus));

        ApiResponses responses = operation.getResponses();

        if (responses == null) {
            responses = new ApiResponses();
            operation.setResponses(responses);
        }

        addExamplesToResponses(responses, examplesByStatus);
    }

    private List<ErrorCode> getErrorCodes(Class<? extends ErrorCode> type) {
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
            throw new IllegalArgumentException(ENUM_TYPE_REQUIRED_MESSAGE);
        }

        return enumValue.name();
    }

    private ApiErrorExample createErrorExample(ErrorCode errorCode) {
        ErrorType type = errorCode.getType();
        ErrorCode responseCode = type == ErrorType.INTERNAL_SERVER_ERROR
                ? CommonErrorCode.INTERNAL_SERVER_ERROR : errorCode;
        return ApiErrorExample.builder()
                .name(getEnumName(responseCode) + "_" + responseCode.getValue())
                .status(ErrorHttpStatus.from(type).value())
                .holder(createExample(responseCode))
                .build();
    }

    private Example createExample(ErrorCode errorCode) {
        Example example = new Example();

        example.setValue(framey.web.response.ApiResponse.fail(errorCode));

        return example;
    }

    private void addExamplesToResponses(ApiResponses responses, Map<Integer, List<ApiErrorExample>> examplesByStatus) {
        examplesByStatus.forEach((status, errorExamples) -> {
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

            for (ApiErrorExample errorExample : errorExamples) {
                if (mediaType.getExamples() == null) {
                    mediaType.setExamples(new LinkedHashMap<>());
                }
                mediaType.getExamples().putIfAbsent(errorExample.getName(), errorExample.getHolder());
            }
        });
    }
}
