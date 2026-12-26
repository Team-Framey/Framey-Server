package framey.archive.application.port.out;

import java.time.Instant;
import java.util.UUID;

public interface ProcessedEventRepository {

    /**
     * 처리 기록을 남긴다. 이미 처리한 이벤트면 기록하지 않고 false를 돌려준다(예외 없음).
     */
    boolean markProcessed(UUID eventId, String eventType, Instant now);
}
