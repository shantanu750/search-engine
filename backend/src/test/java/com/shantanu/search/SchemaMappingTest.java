package com.shantanu.search;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
class SchemaMappingTest {

    @Autowired JdbcTemplate jdbc;
    @Autowired List<JpaRepository<?, ?>> repositories;

    @Test
    void flywayAppliedV1() {
        Integer n = jdbc.queryForObject(
            "SELECT COUNT(*) FROM \"flyway_schema_history\" WHERE \"version\" = '1' AND \"success\" = 1",
            Integer.class);
        assertEquals(1, n);
    }

    @Test
    void everyEntityMapsToItsTable() {
        assertEquals(15, repositories.size());
        repositories.forEach(JpaRepository::count); // fails if a column name is wrong
    }
}
