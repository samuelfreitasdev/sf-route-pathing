package br.com.sf.route.app.config

import br.com.sf.route.core.job.RouteJobQueue
import br.com.sf.route.queue.postgres.PostgresQueue
import br.com.sf.route.queue.redis.RedisStreamsQueue
import br.com.sf.route.repository.JooqRouteJobRepository
import br.com.sf.route.repository.JooqRoutePlanRepository
import io.github.oshai.kotlinlogging.KotlinLogging
import io.lettuce.core.RedisClient
import io.r2dbc.spi.ConnectionFactory
import org.jooq.DSLContext
import org.jooq.SQLDialect
import org.jooq.impl.DSL
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

private val logger = KotlinLogging.logger {}

@Configuration(proxyBeanMethods = false)
class PersistenceConfig {
	@Bean
	fun dslContext(connectionFactory: ConnectionFactory): DSLContext = DSL.using(connectionFactory, SQLDialect.POSTGRES)

	@Bean
	fun routePlanRepository(db: DSLContext) = JooqRoutePlanRepository(db)

	@Bean
	fun routeJobRepository(db: DSLContext) = JooqRouteJobRepository(db)

	@Bean
	fun routeJobQueue(
		properties: RouteProperties,
		db: DSLContext,
	): RouteJobQueue {
		logger.info { "job queue: ${properties.queue.type}" }
		return when (properties.queue.type) {
			"postgres" -> PostgresQueue(db)
			"redis" -> RedisStreamsQueue(RedisClient.create(properties.queue.redisUrl))
			else -> error("route.queue.type must be postgres or redis, not '${properties.queue.type}'")
		}
	}
}
