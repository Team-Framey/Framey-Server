package framey.member.presentation.external.controller;

import framey.member.application.dto.session.IssuedMemberToken;
import framey.member.application.service.session.MemberSessionService;
import framey.member.presentation.external.docs.MemberAuthApiDocs;
import framey.member.presentation.external.dto.request.TokenReissueRequest;
import framey.member.presentation.external.dto.response.MemberTokenResponse;
import framey.security.domain.model.AuthenticatedMember;
import framey.security.presentation.AuthUser;
import framey.web.response.SuccessResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/members/auth")
@RequiredArgsConstructor
public class MemberAuthController implements MemberAuthApiDocs {

    private final MemberSessionService memberSessionService;

    // 토큰 재발급
    @Override
    @PostMapping("/reissue")
    public ResponseEntity<SuccessResponse<MemberTokenResponse>> reissue(
            @RequestHeader("Idempotency-Key") final String requestId,
            @RequestBody final TokenReissueRequest request
    ) {
        final UUID requestUuid = UUID.fromString(requestId);
        final IssuedMemberToken issued = memberSessionService.reissueMemberToken(request.refreshToken(), requestUuid);
        final MemberTokenResponse response = MemberTokenResponse.from(issued);

        return ResponseEntity.ok(SuccessResponse.of(response));
    }

    // 현재 기기 로그아웃
    @Override
    @PostMapping("/logout")
    public ResponseEntity<SuccessResponse<Void>> logout(@AuthUser final AuthenticatedMember member) {
        memberSessionService.logout(member.sessionId());

        return ResponseEntity.ok(SuccessResponse.of("로그아웃되었습니다."));
    }
}
