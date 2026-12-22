package br.com.sf.route.core.job

import br.com.sf.route.core.model.RouteRequest
import java.time.Instant
import java.util.UUID

enum class JobStatus {
	QUEUED,
	RUNNING,
	DONE,
	FAILED,
	CANCELLED,
	;

	val finished get() = this == DONE || this == FAILED || this == CANCELLED
}

data class RouteJob(
	val id: UUID,
	val source: String,
	val request: RouteRequest,
	val solvers: List<String>,
	val status: JobStatus,
	val attempts: Int = 0,
	val planIds: List<UUID> = emptyList(),
	val error: String? = null,
	val createdAt: Instant,
	val updatedAt: Instant,
)
