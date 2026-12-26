package framey.collage.domain.model;

import framey.jpa.DeletableBaseAuditEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Entity
@Table(name = "frame_templates")
public class FrameTemplate extends DeletableBaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long frameId;

    @Column(updatable = false)
    private Long themeId;

    private int photoCount;

    private String backgroundKey;

    private String stickerKey;

    @Column(name = "is_active")
    private boolean active;

    public static FrameTemplate of(
            final Long frameId,
            final Long themeId,
            final int photoCount,
            final String backgroundKey,
            final String stickerKey,
            final boolean active
    ) {
        return new FrameTemplate(
                frameId,
                themeId,
                photoCount,
                backgroundKey,
                stickerKey,
                active
        );
    }
}
