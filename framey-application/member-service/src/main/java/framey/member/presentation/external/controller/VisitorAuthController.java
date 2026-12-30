package framey.member.presentation.external.controller;

import framey.member.application.service.session.VisitorSessionService;
import framey.member.presentation.external.docs.VisitorAuthApiDocs;
import framey.member.presentation.external.dto.response.VisitorTokenResponse;
import framey.web.response.SuccessResponse;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/visitor")
@RequiredArgsConstructor
public class VisitorAuthController implements VisitorAuthApiDocs {

    private final VisitorSessionService visitorSessionService;

    //비회원 토큰 발급
    @Override
    @PostMapping("/auth")
    public ResponseEntity<SuccessResponse<VisitorTokenResponse>> publishVisitorToken(final HttpServletRequest request) {
        final VisitorTokenResponse response = VisitorTokenResponse.from(
                visitorSessionService.publishVisitorToken(
                        request.getRemoteAddr()
                )
        );
        return ResponseEntity.ok(SuccessResponse.of(response, "비회원 토큰이 발급되었습니다."));
    }
}
