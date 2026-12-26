package framey.member.domain.model.terms;

import framey.jpa.BaseEntity;
import framey.member.domain.model.terms.constant.TermsActionType;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Entity
@Table(
        name = "terms_versions",
        uniqueConstraints = {
                @UniqueConstraint(
                    name = "uk_terms_version_code_version",
                    columnNames = {"terms_code", "version"}
                )
        }
)
public class TermsVersion extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long termsVersionId;

    @Column(updatable = false)
    private String termsCode;

    @Column(updatable = false)
    private String version;

    @Column(updatable = false)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(updatable = false)
    private TermsActionType actionType;

    @Column(name = "is_required", updatable = false)
    private boolean required;

    @Column(updatable = false)
    private String contentRef;

    @Column(updatable = false)
    private Instant effectiveAt;

    private Instant endsAt;

    @Column(updatable = false)
    private int displayOrder;

    public static TermsVersion of(
            final Long termsVersionId,
            final String termsCode,
            final String version,
            final String title,
            final TermsActionType actionType,
            final boolean required,
            final String contentRef,
            final Instant effectiveAt,
            final Instant endsAt,
            final int displayOrder
    ) {
        return new TermsVersion(
                termsVersionId,
                termsCode,
                version,
                title,
                actionType,
                required,
                contentRef,
                effectiveAt,
                endsAt,
                displayOrder
        );
    }

    public void endAt(final Instant endsAt) {
        this.endsAt = endsAt;
    }
}
