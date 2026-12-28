package framey.web.swagger;

import io.swagger.v3.oas.models.examples.Example;

public record ApiErrorExample(
        int status,
        String name,
        Example example
) {
}
