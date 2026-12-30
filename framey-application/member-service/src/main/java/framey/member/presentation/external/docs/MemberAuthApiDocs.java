package framey.member.presentation.external.docs;

import framey.member.presentation.external.dto.request.TokenReissueRequest;
import framey.member.presentation.external.dto.response.MemberTokenResponse;
import framey.security.domain.exception.AuthErrorCode;
import framey.security.domain.model.AuthenticatedMember;
import framey.web.response.SuccessResponse;
import framey.web.swagger.annotation.ApiErrorCodeExample;
import framey.web.swagger.annotation.PublicApi;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.ResponseEntity;

@Tag(name = "인증")
public interface MemberAuthApiDocs {

    @PublicApi
    @Operation(
            summary = "회원 토큰 재발급",
            description = "두 토큰을 모두 새로 발급합니다. 응답을 받지 못했으면 10초 안에 같은 Idempotency-Key로 다시 요청합니다."
    )
    @ApiErrorCodeExample(value = AuthErrorCode.class, include = "SESSION_INACTIVE")
    ResponseEntity<SuccessResponse<MemberTokenResponse>> reissue(
            @Parameter(description = "재발급 요청마다 앱이 만드는 UUID v4. 재시도할 때는 같은 값을 보냅니다.")
            @Pattern(regexp = "(?i)[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")
            String requestId,
            @Valid TokenReissueRequest request
    );

    @Operation(summary = "로그아웃", description = "현재 기기의 회원 세션을 폐기합니다.")
    @ApiErrorCodeExample(value = AuthErrorCode.class, include = {"SESSION_INACTIVE", "ACCESS_TOKEN_EXPIRED"})
    ResponseEntity<SuccessResponse<Void>> logout(AuthenticatedMember member);
}
