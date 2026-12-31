package framey.member.presentation.internal.controller;

import framey.member.application.service.session.MemberSessionService;
import framey.member.presentation.internal.dto.response.SessionStatusResponse;
import framey.web.response.SuccessResponse;
import io.swagger.v3.oas.annotations.Hidden;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@Hidden
@RestController
@RequestMapping("/api/v1/member/internal")
@RequiredArgsConstructor
public class InternalMemberSessionController {

    private final MemberSessionService memberSessionService;

    // 다른 서비스의 회원 세션 유효성 확인
    @GetMapping("/{sessionId}")
    public ResponseEntity<SuccessResponse<SessionStatusResponse>> memberSessionStatus(
            @PathVariable final UUID sessionId,
            @RequestParam final Long memberId
    ) {
        final boolean active = memberSessionService.isActive(sessionId, memberId);
        final SessionStatusResponse response = new SessionStatusResponse(active);

        return ResponseEntity.ok(SuccessResponse.of(response));
    }
}
