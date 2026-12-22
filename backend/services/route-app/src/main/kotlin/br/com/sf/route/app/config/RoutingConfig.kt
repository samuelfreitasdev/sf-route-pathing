package br.com.sf.route.app.config

import br.com.sf.route.core.ComputationLimiter
import br.com.sf.route.core.RouteService
import br.com.sf.route.core.SolveListener
import br.com.sf.route.core.solver.Solver
import br.com.sf.route.core.solver.SolverProvider
import io.github.oshai.kotlinlogging.KotlinLogging
import io.micrometer.core.instrument.Gauge
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.Timer
import org.springframework.beans.factory.DisposableBean
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.util.concurrent.TimeUnit
import kotlin.time.toKotlinDuration

private val logger = KotlinLogging.logger {}

class Solvers(
	val byName: Map<String, Solver>,
) : DisposableBean {
	override fun destroy() {
		byName.values.filterIsInstance<AutoCloseable>().forEach { it.close() }
	}
}

fun solveListener(registry: MeterRegistry) =
	SolveListener { solver, vehicle, nanos, failure ->
		Timer
			.builder("route.solve")
			.tag("solver", solver)
			.tag("vehicle", vehicle.name.lowercase())
			.tag("outcome", failure?.javaClass?.simpleName ?: "success")
			.publishPercentileHistogram()
			.register(registry)
			.record(nanos, TimeUnit.NANOSECONDS)
	}

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(RouteProperties::class)
class RoutingConfig {
	@Bean
	fun solvers(
		properties: RouteProperties,
		registry: MeterRegistry,
	): Solvers {
		val start = System.nanoTime()
		val solvers = SolverProvider.loadSolvers(properties.solver)
		val seconds = (System.nanoTime() - start) / 1e9
		Gauge.builder("route.solvers.load.seconds") { seconds }.strongReference(true).register(registry)
		logger.info { "solvers available: ${solvers.keys}" }
		check(properties.defaultSolver in solvers) {
			"default solver '${properties.defaultSolver}' is not available; for graphhopper, set route.solver.graphs-directory"
		}
		return Solvers(solvers)
	}

	@Bean
	fun computationLimiter(
		properties: RouteProperties,
		registry: MeterRegistry,
	): ComputationLimiter {
		val limits = properties.limits
		val limiter = ComputationLimiter(limits.concurrentComputations, limits.waitingRequests, limits.maxWait.toKotlinDuration())
		Gauge.builder("route.computations.active") { limiter.active }.strongReference(true).register(registry)
		return limiter
	}

	@Bean
	fun routeService(
		solvers: Solvers,
		properties: RouteProperties,
		limiter: ComputationLimiter,
		registry: MeterRegistry,
	): RouteService = RouteService(solvers.byName, properties.defaultSolver, limiter, solveListener(registry))
}
