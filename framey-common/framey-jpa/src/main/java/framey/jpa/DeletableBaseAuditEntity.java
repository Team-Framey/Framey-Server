package framey.jpa;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import lombok.Getter;

import java.time.Instant;

@Getter
@MappedSuperclass
public abstract class DeletableBaseAuditEntity extends BaseAuditEntity {

    @Column(name = "deleted_at")
    private Instant deletedAt;

    public boolean isDeleted() {
        return deletedAt != null;
    }

    protected void markDeleted(final Instant now) {
        if (isDeleted()) {
            return;
        }

        this.deletedAt = now;
    }

    protected void clearDeletedAt() {
        this.deletedAt = null;
    }
}
