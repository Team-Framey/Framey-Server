package framey.member.presentation.internal.controller;

import framey.member.application.service.session.VisitorSessionService;
import framey.member.presentation.internal.dto.response.SessionStatusResponse;
import framey.member.presentation.internal.dto.response.VisitorSessionVerificationResponse;
import framey.security.presentation.BearerTokenResolver;
import framey.web.response.SuccessResponse;
import io.swagger.v3.oas.annotations.Hidden;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Hidden
@RestController
@RequestMapping("/api/v1/visitor/internal")
@RequiredArgsConstructor
public class InternalVisitorSessionController {

    private final VisitorSessionService visitorSessionService;

    //세션 상태 조회
    @GetMapping("/session/status")
    public ResponseEntity<SuccessResponse<SessionStatusResponse>> visitorSessionStatus(
            @RequestHeader(HttpHeaders.AUTHORIZATION) final List<String> authorization
    ) {
        return ResponseEntity.ok(SuccessResponse.of(new SessionStatusResponse(
                    BearerTokenResolver.resolve(authorization)
                            .map(visitorSessionService::isActive)
                            .orElse(false))
                )
        );
    }

    @PostMapping("/verify")
    public ResponseEntity<SuccessResponse<VisitorSessionVerificationResponse>>
            verifyAndVisitorSessionExtendExpirationTime(
            @RequestHeader(HttpHeaders.AUTHORIZATION) final List<String> authorization
    ) {
        return ResponseEntity.ok(SuccessResponse.of(VisitorSessionVerificationResponse.from(
                        BearerTokenResolver.resolve(authorization)
                                .flatMap(visitorSessionService::authenticateAfterTimeExtend)
                                .orElse(null))
        ));
    }
}
