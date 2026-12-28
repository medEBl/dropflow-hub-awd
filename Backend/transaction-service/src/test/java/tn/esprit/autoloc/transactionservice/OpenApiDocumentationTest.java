package tn.esprit.autoloc.transactionservice;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import tn.esprit.autoloc.transactionservice.config.OpenApiConfig;
import tn.esprit.autoloc.transactionservice.controller.FinancialTransactionController;
import tn.esprit.autoloc.transactionservice.controller.SettlementController;

import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class OpenApiDocumentationTest {

    @Test
    void declaresApiMetadataAndFinancialRoutes() throws Exception {
        OpenAPIDefinition definition = OpenApiConfig.class.getAnnotation(OpenAPIDefinition.class);
        assertNotNull(definition);
        assertEquals("DropFlow Transaction Service API", definition.info().title());
        assertEquals("1.0", definition.info().version());
        assertEquals("API financière de DropFlow Hub.", definition.info().description());

        assertEquals("/api/transactions", FinancialTransactionController.class
                .getAnnotation(RequestMapping.class).value()[0]);
        var merchantWallet = FinancialTransactionController.class.getMethod("merchantWallet", String.class);
        assertEquals("/merchant/{merchantId}/wallet", merchantWallet.getAnnotation(GetMapping.class).value()[0]);
        assertEquals("/api/settlements", SettlementController.class
                .getAnnotation(RequestMapping.class).value()[0]);

        Properties properties = new Properties();
        try (var stream = getClass().getClassLoader().getResourceAsStream("application.properties")) {
            assertNotNull(stream);
            properties.load(stream);
        }
        assertEquals("${SWAGGER_ENABLED:false}", properties.getProperty("springdoc.api-docs.enabled"));
        assertEquals("${SWAGGER_ENABLED:false}", properties.getProperty("springdoc.swagger-ui.enabled"));
    }
}
