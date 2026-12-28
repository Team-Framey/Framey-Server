package framey.collage.domain.model;

import framey.jpa.DeletableBaseAuditEntity;

import jakarta.persistence.*;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Entity
@Table(name = "themes",
        uniqueConstraints =
            @UniqueConstraint(
                    name = "uk_theme_code",
                    columnNames = "code"
        )
)
public class Theme extends DeletableBaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long themeId;

    @Column(updatable = false)
    private String code;

    private String displayName;

    private int displayOrder;

    @Column(name = "is_active")
    private boolean active;

    public static Theme of(
            final Long themeId,
            final String code,
            final String displayName,
            final int displayOrder,
            final boolean active
    ) {
        return new Theme(
                themeId,
                code,
                displayName,
                displayOrder,
                active
        );
    }
}
