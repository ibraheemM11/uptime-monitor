package dev.uptime.monitor.stats;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import dev.uptime.monitor.check.CheckStatus;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Reporting queries in plain SQL. JPA is a good fit for saving and loading single objects; aggregations,
 * percentiles and window functions are clearer and faster when PostgreSQL does them directly.
 */
@Repository
public class StatsRepository {

	private final JdbcClient jdbc;

	public StatsRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public TargetStats stats(Long targetId, StatsPeriod period, Instant from, Instant to) {
		return jdbc.sql("""
				SELECT count(*)                                         AS total,
				       count(*) FILTER (WHERE status = 'UP')            AS up,
				       round(avg(response_time_ms) FILTER (WHERE http_status IS NOT NULL))::int AS avg_ms,
				       round(percentile_cont(0.95) WITHIN GROUP (ORDER BY response_time_ms)
				             FILTER (WHERE http_status IS NOT NULL))::int AS p95_ms,
				       min(response_time_ms) FILTER (WHERE http_status IS NOT NULL) AS min_ms,
				       max(response_time_ms) FILTER (WHERE http_status IS NOT NULL) AS max_ms
				FROM check_results
				WHERE target_id = :targetId AND checked_at >= :from AND checked_at <= :to
				""")
			.param("targetId", targetId)
			.param("from", toDb(from))
			.param("to", toDb(to))
			.query((rs, row) -> {
				long total = rs.getLong("total");
				long up = rs.getLong("up");
				return new TargetStats(targetId, period.label(), from, to, total, up, uptimePercent(total, up),
						integer(rs, "avg_ms"), integer(rs, "p95_ms"), integer(rs, "min_ms"), integer(rs, "max_ms"));
			})
			.single();
	}

	/**
	 * Groups consecutive checks with the same status ("gaps and islands"): lag() finds where the status changes,
	 * a running sum numbers each run, and every DOWN run is joined to the run after it, whose first check is
	 * when the target came back. Incidents that ended before the period are left out.
	 */
	public List<Incident> incidents(Long targetId, Instant from, Instant now, int limit) {
		return jdbc.sql("""
				WITH changes AS (
				    SELECT id, checked_at, status, error,
				           CASE WHEN status IS DISTINCT FROM lag(status) OVER (ORDER BY checked_at, id)
				                THEN 1 ELSE 0 END AS is_change
				    FROM check_results
				    WHERE target_id = :targetId
				),
				numbered AS (
				    SELECT *, sum(is_change) OVER (ORDER BY checked_at, id ROWS UNBOUNDED PRECEDING) AS run
				    FROM changes
				),
				runs AS (
				    SELECT run, status,
				           min(checked_at)                                  AS started_at,
				           count(*)                                         AS checks,
				           (array_agg(error ORDER BY checked_at, id))[1]    AS first_error
				    FROM numbered
				    GROUP BY run, status
				)
				SELECT down.started_at, up.started_at AS ended_at, down.checks, down.first_error
				FROM runs down
				LEFT JOIN runs up ON up.run = down.run + 1
				WHERE down.status = 'DOWN'
				  AND (up.started_at IS NULL OR up.started_at >= :from)
				ORDER BY down.started_at DESC
				LIMIT :limit
				""")
			.param("targetId", targetId)
			.param("from", toDb(from))
			.param("limit", limit)
			.query((rs, row) -> {
				Instant startedAt = instant(rs, "started_at");
				Instant endedAt = instant(rs, "ended_at");
				Instant end = endedAt != null ? endedAt : now;
				return new Incident(startedAt, endedAt, endedAt == null,
						Math.max(0, end.getEpochSecond() - startedAt.getEpochSecond()), rs.getLong("checks"),
						rs.getString("first_error"));
			})
			.list();
	}

	/** LATERAL runs the subquery once per target: its latest check, and its figures for the period. */
	public List<TargetOverview> overview(Instant from) {
		return jdbc.sql("""
				SELECT t.id, t.name, t.url, t.enabled, t.last_checked_at,
				       latest.status AS current_status,
				       period.total, period.up, period.avg_ms
				FROM targets t
				LEFT JOIN LATERAL (
				    SELECT status FROM check_results c
				    WHERE c.target_id = t.id
				    ORDER BY checked_at DESC
				    LIMIT 1
				) latest ON true
				LEFT JOIN LATERAL (
				    SELECT count(*) AS total,
				           count(*) FILTER (WHERE status = 'UP') AS up,
				           round(avg(response_time_ms) FILTER (WHERE http_status IS NOT NULL))::int AS avg_ms
				    FROM check_results c
				    WHERE c.target_id = t.id AND c.checked_at >= :from
				) period ON true
				ORDER BY t.id
				""")
			.param("from", toDb(from))
			.query((rs, row) -> {
				String status = rs.getString("current_status");
				return new TargetOverview(rs.getLong("id"), rs.getString("name"), rs.getString("url"),
						rs.getBoolean("enabled"), status == null ? null : CheckStatus.valueOf(status),
						instant(rs, "last_checked_at"), uptimePercent(rs.getLong("total"), rs.getLong("up")),
						integer(rs, "avg_ms"));
			})
			.list();
	}

	/** Percentage with two decimals, or null when there are no checks to base it on. */
	static Double uptimePercent(long total, long up) {
		return total == 0 ? null : Math.round(10_000.0 * up / total) / 100.0;
	}

	private static OffsetDateTime toDb(Instant instant) {
		return instant.atOffset(ZoneOffset.UTC);
	}

	private static Instant instant(ResultSet rs, String column) throws SQLException {
		OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
		return value == null ? null : value.toInstant();
	}

	private static Integer integer(ResultSet rs, String column) throws SQLException {
		int value = rs.getInt(column);
		return rs.wasNull() ? null : value;
	}

}
