package framey.archive.application.port.out;

import java.util.Collection;
import java.util.Optional;

import framey.archive.application.dto.ImageFile;
import framey.archive.application.dto.PresignedUrl;

public interface ArchiveImageStorage {

    PresignedUrl createUploadUrl(String key, ImageFile file);

    PresignedUrl createViewUrl(String key);

    Optional<ImageFile> find(String key);

    /**
     * 원본 파일이 없으면 UPLOADED_IMAGE_NOT_FOUND를 던진다.
     */
    void copy(String sourceKey, String targetKey);

    void delete(Collection<String> keys);

    /**
     * 접두어 아래의 파일을 모두 지운다. 접두어는 비어 있지 않고 '/'로 끝나야 한다.
     */
    void deleteByPrefix(String prefix);
}
