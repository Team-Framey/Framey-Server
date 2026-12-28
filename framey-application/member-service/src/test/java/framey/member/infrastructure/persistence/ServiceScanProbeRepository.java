package framey.member.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import framey.member.domain.model.account.Member;

interface ServiceScanProbeRepository extends JpaRepository<Member, Long> {
}
