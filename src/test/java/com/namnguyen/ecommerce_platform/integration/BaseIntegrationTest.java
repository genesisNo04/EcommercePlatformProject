package com.namnguyen.ecommerce_platform.integration;

import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;

@AutoConfigureMockMvc(addFilters = false)
@Import(NoOpCacheTestConfig.class)
public abstract class BaseIntegrationTest extends AbstractIntegrationTestSupport {
}
