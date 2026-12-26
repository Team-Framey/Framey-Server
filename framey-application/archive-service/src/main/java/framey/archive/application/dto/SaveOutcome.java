package framey.archive.application.dto;

public enum SaveOutcome {
    CREATED,
    REPLACED,
    /** 같은 업로드 ID가 이미 저장돼 있다. 앱의 재시도로 본다. */
    ALREADY_SAVED,
    /** 더 늦게 발급된 업로드가 이미 저장돼 있어 반영하지 않았다. */
    STALE
}
