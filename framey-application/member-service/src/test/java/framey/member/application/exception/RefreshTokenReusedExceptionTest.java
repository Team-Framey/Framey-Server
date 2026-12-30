package framey.member.application.exception;

import framey.member.application.service.session.MemberSessionService;
import framey.security.domain.exception.AuthErrorCode;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class RefreshTokenReusedExceptionTest {

    @Test
    @DisplayName("재사용 예외는 항상 비활성 세션 오류 코드를 사용한다")
    void fixesErrorCodeToInactiveSession() {
        final RefreshTokenReusedException exception = new RefreshTokenReusedException();

        assertThat(exception.getErrorCode()).isSameAs(AuthErrorCode.SESSION_INACTIVE);
        assertThat(exception.getMessage()).isEqualTo(AuthErrorCode.SESSION_INACTIVE.getMessage());
    }

    @Test
    @DisplayName("재사용 예외로 세션 폐기 트랜잭션이 롤백되지 않도록 설정한다")
    void preservesNoRollbackForTokenReuse() throws NoSuchMethodException {
        final Transactional transactional = MemberSessionService.class
                .getMethod("reissueMemberToken", String.class, UUID.class)
                .getAnnotation(Transactional.class);

        assertThat(transactional).isNotNull();
        assertThat(transactional.noRollbackFor()).contains(RefreshTokenReusedException.class);
    }
}
