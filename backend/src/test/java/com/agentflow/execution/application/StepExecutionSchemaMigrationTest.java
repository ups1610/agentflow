package com.agentflow.execution.application;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.flywaydb.core.Flyway;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;

class StepExecutionSchemaMigrationTest {

    @Test
    void addsAttemptNumberAndPreservesExistingRows() throws Exception {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:legacy-step-executions;DB_CLOSE_DELAY=-1");
        dataSource.setUser("sa");

        try (var connection = dataSource.getConnection();
             var statement = connection.createStatement()) {
            statement.execute("CREATE TABLE step_executions (id BIGINT PRIMARY KEY)");
            statement.execute("INSERT INTO step_executions (id) VALUES (42)");
        }

        Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .baselineOnMigrate(true)
                .baselineVersion("0")
                .load()
                .migrate();

        try (var connection = dataSource.getConnection();
             var statement = connection.createStatement();
             var resultSet = statement.executeQuery(
                     "SELECT id, attempt_number FROM step_executions WHERE id = 42")) {
            resultSet.next();
            assertEquals(42L, resultSet.getLong("id"));
            assertEquals(1, resultSet.getInt("attempt_number"));
        }
    }
}
