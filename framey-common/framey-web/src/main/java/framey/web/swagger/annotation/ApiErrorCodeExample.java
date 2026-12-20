package framey.web.swagger.annotation;

import framey.web.exception.BusinessException;
import framey.web.response.ErrorCode;
import java.lang.annotation.ElementType;
import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Repeatable(ApiErrorCodeExamples.class)
public @interface ApiErrorCodeExample {

    Class<? extends ErrorCode>[] value();

    String[] include() default {};

    Class<? extends RuntimeException> exception() default BusinessException.class;
}
