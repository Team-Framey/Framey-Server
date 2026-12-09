package framey.member.infrastructure.persistence;

import framey.member.domain.model.Member;
import org.springframework.data.jpa.repository.JpaRepository;

interface ServiceScanProbeRepository extends JpaRepository<Member, Long> {
}
