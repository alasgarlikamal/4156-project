/*
	AI usage: Test documentation: Fable 5.2, token count unavailable
 */
package com.perihelionApi;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * Integration test that the application starts: Spring creates and wires
 * every bean, and the SQLite database is opened and {@code schema.sql} run.
 * Nothing is mocked.
 */
@SpringBootTest
@ActiveProfiles("test")
class PerihelionApiApplicationTests {

	@Test
	void contextLoads() {
	}

}
