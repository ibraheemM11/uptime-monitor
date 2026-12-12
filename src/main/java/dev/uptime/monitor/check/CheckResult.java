package dev.uptime.monitor.check;

import java.time.Instant;

import dev.uptime.monitor.target.Target;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** The result of one check of one target. Maps to the table "check_results". */
@Entity
@Table(name = "check_results")
public class CheckResult {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "target_id")
	private Target target;

	@Column(nullable = false)
	private Instant checkedAt;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private CheckStatus status;

	private Integer httpStatus;

	@Column(nullable = false)
	private int responseTimeMs;

	private String error;

	/** Required by JPA. */
	protected CheckResult() {
	}

	public CheckResult(Target target, Instant checkedAt, CheckOutcome outcome) {
		this.target = target;
		this.checkedAt = checkedAt;
		this.status = outcome.statusFor(target.getExpectedStatus());
		this.httpStatus = outcome.httpStatus();
		this.responseTimeMs = outcome.responseTimeMs();
		this.error = outcome.errorFor(target.getExpectedStatus());
	}

	public Long getId() {
		return id;
	}

	public Instant getCheckedAt() {
		return checkedAt;
	}

	public CheckStatus getStatus() {
		return status;
	}

	public Integer getHttpStatus() {
		return httpStatus;
	}

	public int getResponseTimeMs() {
		return responseTimeMs;
	}

	public String getError() {
		return error;
	}

}
