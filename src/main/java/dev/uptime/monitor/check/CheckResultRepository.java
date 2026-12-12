package dev.uptime.monitor.check;

import java.time.Instant;
import java.util.List;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface CheckResultRepository extends JpaRepository<CheckResult, Long> {

	/** Spring Data writes the SQL from the method name: WHERE target_id = ? ORDER BY checked_at DESC LIMIT ?. */
	List<CheckResult> findByTargetIdOrderByCheckedAtDesc(Long targetId, Limit limit);

	/** One DELETE statement, instead of loading every old row into memory first. */
	@Transactional
	@Modifying
	@Query("DELETE FROM CheckResult c WHERE c.checkedAt < :cutoff")
	int deleteOlderThan(Instant cutoff);

}
