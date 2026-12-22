package br.com.sf.route.repository

import io.r2dbc.spi.ConnectionFactories
import org.flywaydb.core.Flyway
import org.jooq.DSLContext
import org.jooq.SQLDialect
import org.jooq.impl.DSL
import org.testcontainers.postgresql.PostgreSQLContainer
import org.testcontainers.utility.DockerImageName

/** One PostGIS container per test run, with the migrations applied. Needs Docker. */
object TestDatabase {
	val container: PostgreSQLContainer by lazy {
		PostgreSQLContainer(DockerImageName.parse("postgis/postgis:18-3.7-alpine").asCompatibleSubstituteFor("postgres"))
			.also {
				it.start()
				Flyway
					.configure()
					.dataSource(it.jdbcUrl, it.username, it.password)
					.load()
					.migrate()
			}
	}

	val r2dbcUrl: String
		get() = "r2dbc:postgresql://${container.host}:${container.firstMappedPort}/${container.databaseName}"

	val db: DSLContext by lazy {
		val url = "r2dbc:postgresql://${container.username}:${container.password}@${r2dbcUrl.substringAfter("//")}"
		DSL.using(ConnectionFactories.get(url), SQLDialect.POSTGRES)
	}
}
