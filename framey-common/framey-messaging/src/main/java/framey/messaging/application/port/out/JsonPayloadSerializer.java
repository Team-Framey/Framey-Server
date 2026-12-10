package framey.messaging.application.port.out;

public interface JsonPayloadSerializer {
    // 이벤트 페이로드 객체를 JSON 문자열로 변환
    String serialize(Object payload);
}
