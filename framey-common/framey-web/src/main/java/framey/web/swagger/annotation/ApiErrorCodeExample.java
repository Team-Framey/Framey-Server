package framey.web.swagger.annotation;

import framey.web.exception.BusinessException;
import framey.web.response.ErrorCode;
import java.lang.annotation.*;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Repeatable(ApiErrorCodeExamples.class)
public @interface ApiErrorCodeExample {

    Class<? extends ErrorCode>[] value();

    String[] include() default {};

    Class<? extends RuntimeException> exception() default BusinessException.class;
}
