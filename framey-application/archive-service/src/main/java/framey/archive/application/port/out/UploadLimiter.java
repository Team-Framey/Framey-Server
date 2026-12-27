package framey.archive.application.port.out;

public interface UploadLimiter {

    /**
     * 업로드 주소 발급 횟수를 하나 쓴다. 한도를 넘으면 다시 시도할 수 있는 시간을 담아 TOO_MANY_REQUESTS를 던진다.
     */
    void acquire(Long memberId);
}
