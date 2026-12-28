package framey.security.presentation;

import java.lang.annotation.*;

import io.swagger.v3.oas.annotations.Parameter;

@Documented
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
@Parameter(hidden = true)
public @interface AuthUser {
}
