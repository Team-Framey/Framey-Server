package framey.archive.application.service;

import java.util.concurrent.Semaphore;
import java.util.function.Supplier;

import framey.web.exception.BusinessException;
import framey.web.exception.CommonErrorCode;

/**
 * S3가 느려져도 저장 요청이 서버 스레드를 모두 차지하지 않게 한 서버에서 동시에 처리하는 저장 수를 제한한다.
 * 기다리게 하면 그동안 스레드를 차지하므로 자리가 없으면 바로 거부한다.
 */
public class ConcurrentSaveLimiter {

    private final Semaphore permits;

    public ConcurrentSaveLimiter(final int maxConcurrent) {
        this.permits = new Semaphore(maxConcurrent);
    }

    public <T> T run(final Supplier<T> save) {
        if (!permits.tryAcquire()) {
            throw new BusinessException(CommonErrorCode.SERVICE_UNAVAILABLE, "동시에 처리할 수 있는 저장 수 초과");
        }
        try {
            return save.get();
        } finally {
            permits.release();
        }
    }
}
