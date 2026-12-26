package framey.archive.domain.model;

import framey.jpa.BaseEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Entity
@Table(name = "collage_archive",
        uniqueConstraints = {
                @UniqueConstraint(
                    name = "uk_archived_collage_member_work",
                    columnNames = {"member_id", "work_id"}
                ),
                @UniqueConstraint(
                    name = "uk_archive_member_slot",
                    columnNames = {"member_id", "slot_no"}
                )
        })
public class CollageArchive extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long archiveId;

    @Column(updatable = false)
    private Long memberId;

    @Column(updatable = false)
    private UUID workId;

    @Column(updatable = false)
    private int slotNo;

    @Version
    private long version;

    private Long themeId;

    private String themeName;

    private String imageKey;

    private String thumbnailKey;

    private Instant savedAt;

    public static CollageArchive of(
            final Long memberId,
            final UUID workId,
            final int slotNo,
            final Long themeId,
            final String themeName,
            final String imageKey,
            final String thumbnailKey,
            final Instant savedAt
    ) {
        return new CollageArchive(
                null,
                memberId,
                workId,
                slotNo,
                0L,
                themeId,
                themeName,
                imageKey,
                thumbnailKey,
                savedAt
        );
    }

    public static CollageArchive restore(
            final Long archiveId,
            final Long memberId,
            final UUID workId,
            final int slotNo,
            final long version,
            final Long themeId,
            final String themeName,
            final String imageKey,
            final String thumbnailKey,
            final Instant savedAt
    ) {
        return new CollageArchive(
                archiveId,
                memberId,
                workId,
                slotNo,
                version,
                themeId,
                themeName,
                imageKey,
                thumbnailKey,
                savedAt
        );
    }

    public void resave(
            final Long themeId,
            final String themeName,
            final String imageKey,
            final String thumbnailKey,
            final Instant savedAt
    ) {
        this.themeId = themeId;
        this.themeName = themeName;
        this.imageKey = imageKey;
        this.thumbnailKey = thumbnailKey;
        this.savedAt = savedAt;
    }
}
