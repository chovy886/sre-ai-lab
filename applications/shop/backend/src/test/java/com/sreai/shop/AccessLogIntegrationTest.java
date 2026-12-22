package com.sreai.shop;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:shop-access-log;MODE=MySQL;DATABASE_TO_LOWER=TRUE;"
                + "CASE_INSENSITIVE_IDENTIFIERS=TRUE;DB_CLOSE_DELAY=-1",
        "shop.order.expiry-scan-initial-ms=3600000",
        "shop.metrics.refresh-ms=3600000"
})
@ActiveProfiles("test")
@AutoConfigureMockMvc
class AccessLogIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void logsBoundedRouteFieldsWithoutSensitiveRequestData() throws Exception {
        Logger logger = (Logger) LoggerFactory.getLogger("com.sreai.shop.access");
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            mockMvc.perform(get("/api/store/categories")
                            .queryParam("token", "query-secret-must-not-be-logged")
                            .header("Authorization", "Bearer header-secret-must-not-be-logged")
                            .header("X-Request-Id", "access-test-001"))
                    .andExpect(status().isOk());

            ILoggingEvent success = appender.list.getLast();
            assertThat(success.getFormattedMessage()).isEqualTo("HTTP request completed");
            assertThat(success.getMDCPropertyMap())
                    .containsEntry("httpMethod", "GET")
                    .containsEntry("route", "/api/store/categories")
                    .containsEntry("httpStatus", "200")
                    .containsEntry("requestId", "access-test-001")
                    .containsKey("durationMs")
                    .doesNotContainKey("errorCode");
            assertThat(success.getFormattedMessage())
                    .doesNotContain("query-secret")
                    .doesNotContain("header-secret");

            mockMvc.perform(get("/api/admin/orders")
                            .header("X-Request-Id", "access-test-002")
                            .header("Cookie", "SHOP_SESSION=cookie-secret-must-not-be-logged"))
                    .andExpect(status().isUnauthorized());

            ILoggingEvent denied = appender.list.getLast();
            assertThat(denied.getMDCPropertyMap())
                    .containsEntry("httpStatus", "401")
                    .containsEntry("errorCode", "UNAUTHENTICATED")
                    .containsEntry("requestId", "access-test-002");
            assertThat(denied.getFormattedMessage()).doesNotContain("cookie-secret");
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }
}
