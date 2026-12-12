package dev.uptime.monitor.target;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface TargetRepository extends JpaRepository<Target, Long> {

	/** Enabled targets that have never been checked, or whose interval has passed since the last check. */
	@Query(nativeQuery = true, value = """
			SELECT * FROM targets
			WHERE enabled
			  AND (last_checked_at IS NULL
			       OR last_checked_at + make_interval(secs => interval_seconds) <= now())
			ORDER BY id
			""")
	List<Target> findDue();

}
