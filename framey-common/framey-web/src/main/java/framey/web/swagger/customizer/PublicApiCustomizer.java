package framey.web.swagger.customizer;

import java.util.ArrayList;

import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.web.method.HandlerMethod;

import framey.web.swagger.annotation.PublicApi;
import io.swagger.v3.oas.models.Operation;

public class PublicApiCustomizer implements OperationCustomizer {

    @Override
    public Operation customize(final Operation operation, final HandlerMethod handlerMethod) {
        if (isPublicApi(handlerMethod)) {
            operation.setSecurity(new ArrayList<>());
        }

        return operation;
    }

    private boolean isPublicApi(final HandlerMethod handlerMethod) {
        return handlerMethod.hasMethodAnnotation(PublicApi.class)
                || handlerMethod.getBeanType().isAnnotationPresent(PublicApi.class);
    }
}
