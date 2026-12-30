package framey.member.presentation.external.docs;

import framey.member.presentation.external.dto.response.VisitorTokenResponse;
import framey.web.exception.CommonErrorCode;
import framey.web.response.SuccessResponse;
import framey.web.swagger.annotation.ApiErrorCodeExample;
import framey.web.swagger.annotation.PublicApi;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;

@Tag(name = "인증")
public interface VisitorAuthApiDocs {

    @PublicApi
    @Operation(
            summary = "비회원 토큰 발급",
            description = "로그인 없이 사용할 비회원 토큰을 발급합니다. 마지막 이용 시점부터 30분이 지나면 만료됩니다."
    )
    @ApiErrorCodeExample(value = CommonErrorCode.class, include = {"TOO_MANY_REQUESTS", "SERVICE_UNAVAILABLE"})
    ResponseEntity<SuccessResponse<VisitorTokenResponse>> publishVisitorToken(
            @Parameter(hidden = true) HttpServletRequest request
    );
}
