package framey.member.application.exception;

import framey.security.domain.exception.AuthErrorCode;
import framey.web.exception.BusinessException;

// 세션 폐기를 롤백하지 않기 위한 전용 예외
public class RefreshTokenReusedException extends BusinessException {

    public RefreshTokenReusedException() {
        super(AuthErrorCode.SESSION_INACTIVE);
    }
}
