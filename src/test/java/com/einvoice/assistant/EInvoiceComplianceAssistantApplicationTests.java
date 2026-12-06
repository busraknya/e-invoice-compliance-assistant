package com.einvoice.assistant;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

// CI has no real key: use a fake one. Tests never call the real model.
@SpringBootTest(properties = "GEMINI_API_KEY=test-key-not-real")
class EInvoiceComplianceAssistantApplicationTests {

	@Test
	void contextLoads() {
	}

}
