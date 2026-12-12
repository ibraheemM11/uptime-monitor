package dev.uptime.monitor.alert;

import java.util.List;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface AlertRepository extends JpaRepository<Alert, Long> {

	/** JOIN FETCH loads each alert's target in the same query, instead of one extra query per alert. */
	@Query("SELECT a FROM Alert a JOIN FETCH a.target ORDER BY a.createdAt DESC, a.id DESC")
	List<Alert> findLatest(Limit limit);

}
