package com.femcoders.tico.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

// "test" goes last so its H2 datasource overrides the one from "dev".
@SpringBootTest(properties = "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect")
@AutoConfigureMockMvc
@ActiveProfiles({ "dev", "test" })
class ApiDocsCompletenessDevIT {

    // "METHOD path" -> the 2xx code first, then the error codes that must be documented.
    private static final Map<String, String> EXPECTED = new LinkedHashMap<>();

    static {
        // AuthController (login is documented by OpenApiConfig, not here)
        expect("POST /api/auth/logout", "204");
        expect("GET /api/auth/me", "200", "401");
        expect("GET /api/auth/csrf", "200", "401");
        expect("POST /api/auth/password/request", "200", "400");
        expect("POST /api/auth/password/confirm", "200", "400");
        // ActivationController
        expect("POST /api/activation/activate", "200", "400");
        expect("POST /api/activation/resend", "200", "400");
        // TicketController
        expect("POST /api/tickets", "201", "400", "401");
        expect("GET /api/tickets", "200", "401", "403");
        expect("GET /api/tickets/my-tickets", "200", "401");
        expect("GET /api/tickets/assigned", "200", "401");
        expect("PATCH /api/tickets/{id}/assign-admin", "200", "400", "401", "403", "404", "409");
        expect("PATCH /api/tickets/{id}/priority", "200", "400", "401", "403", "404", "409");
        expect("PATCH /api/tickets/{id}/status", "200", "400", "401", "403", "404", "409");
        expect("PATCH /api/tickets/{id}/close", "200", "400", "401", "403", "404", "409");
        expect("PATCH /api/tickets/{id}/reopen", "200", "401", "404", "409");
        expect("POST /api/tickets/{id}/labels/{labelId}", "200", "401", "403", "404", "409");
        expect("DELETE /api/tickets/{id}/labels/{labelId}", "200", "401", "403", "404", "409");
        expect("GET /api/tickets/{id}/detail", "200", "401", "404");
        // TicketMessageController
        expect("GET /api/tickets/{ticketId}/messages", "200", "401", "404");
        expect("POST /api/tickets/{ticketId}/messages", "201", "400", "401", "404");
        // LabelController
        expect("POST /api/labels", "201", "400", "401", "403", "409");
        expect("GET /api/labels", "200", "401");
        expect("GET /api/labels/active", "200", "401");
        expect("GET /api/labels/filter", "200", "401");
        expect("PUT /api/labels/{id}", "200", "400", "401", "403", "404", "409");
        expect("PATCH /api/labels/{id}/deactivate", "204", "401", "403", "404");
        expect("PATCH /api/labels/{id}/activate", "200", "401", "403", "404");
        // NotificationController
        expect("GET /api/notifications", "200", "401");
        expect("GET /api/notifications/unread", "200", "401");
        expect("PUT /api/notifications/{id}/read", "200", "401", "404");
        expect("PUT /api/notifications/read-all", "200", "401");
        // UserController
        expect("POST /api/users", "201", "400", "401", "403", "409");
        expect("GET /api/users", "200", "401", "403");
        expect("GET /api/users/admins", "200", "401", "403");
        expect("GET /api/users/{id}", "200", "401", "403", "404");
        expect("PUT /api/users/{id}", "200", "400", "401", "403", "404", "409");
        expect("PATCH /api/users/{id}/active", "200", "401", "403", "404");
    }

    private static final Set<String> HTTP_METHODS = Set.of("get", "put", "post", "delete", "patch", "head", "options", "trace");

    private static void expect(String operation, String... codes) {
        EXPECTED.put(operation, String.join(",", codes));
    }

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping handlerMapping;

    private JsonNode paths() throws Exception {
        String body = mockMvc.perform(get("/v3/api-docs")).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).path("paths");
    }

    /** All documented operations under /api/, keyed as "METHOD path". */
    private Map<String, JsonNode> apiOperations() throws Exception {
        Map<String, JsonNode> operations = new LinkedHashMap<>();
        paths().fields().forEachRemaining(path -> {
            if (!path.getKey().startsWith("/api/")) {
                return;
            }
            path.getValue().fields().forEachRemaining(op -> {
                if (HTTP_METHODS.contains(op.getKey())) {
                    operations.put(op.getKey().toUpperCase() + " " + path.getKey(), op.getValue());
                }
            });
        });
        return operations;
    }

    /** Every "METHOD path" under /api/ mapped by the application controllers, read from Spring MVC itself. */
    private Set<String> controllerOperations() {
        Set<String> operations = new HashSet<>();
        handlerMapping.getHandlerMethods().forEach((info, method) -> {
            if (!method.getBeanType().getPackageName().startsWith("com.femcoders.tico.controller")) {
                return;
            }
            Set<String> patterns = info.getPathPatternsCondition().getPatternValues();
            Set<RequestMethod> methods = info.getMethodsCondition().getMethods();
            if (methods.isEmpty()) {
                // @RequestMapping without a method: it answers every HTTP method.
                methods = EnumSet.allOf(RequestMethod.class);
            }
            for (String pattern : patterns) {
                if (!pattern.startsWith("/api/")) {
                    continue;
                }
                for (RequestMethod requestMethod : methods) {
                    operations.add(requestMethod.name() + " " + pattern);
                }
            }
        });
        return operations;
    }

    @Test
    void should_document_every_operation_of_the_controllers() throws Exception {
        Set<String> mapped = controllerOperations();

        assertThat(mapped).containsAll(EXPECTED.keySet());
        assertThat(apiOperations().keySet()).containsAll(mapped);
    }

    @Test
    void should_give_every_api_operation_a_summary_and_described_responses() throws Exception {
        List<String> problems = new ArrayList<>();
        apiOperations().forEach((name, op) -> {
            if (op.path("summary").asText("").isBlank()) {
                problems.add(name + ": blank summary");
            }
            JsonNode responses = op.path("responses");
            boolean hasSuccess = false;
            for (var it = responses.fields(); it.hasNext();) {
                var response = it.next();
                if (response.getKey().startsWith("2")) {
                    hasSuccess = true;
                }
                if (response.getValue().path("description").asText("").isBlank()) {
                    problems.add(name + ": blank description for " + response.getKey());
                }
            }
            if (!hasSuccess) {
                problems.add(name + ": no 2xx response");
            }
        });

        assertThat(problems).isEmpty();
    }

    @Test
    void should_document_the_real_success_code_and_error_codes_of_each_endpoint() throws Exception {
        Map<String, JsonNode> operations = apiOperations();
        List<String> problems = new ArrayList<>();
        EXPECTED.forEach((name, codes) -> {
            JsonNode op = operations.get(name);
            if (op == null) {
                problems.add(name + ": not documented");
                return;
            }
            List<String> wanted = Arrays.asList(codes.split(","));
            String success = wanted.get(0);
            List<String> actualSuccess = new ArrayList<>();
            op.path("responses").fieldNames().forEachRemaining(code -> {
                if (code.startsWith("2")) {
                    actualSuccess.add(code);
                }
            });
            if (!actualSuccess.equals(List.of(success))) {
                problems.add(name + ": 2xx documented " + actualSuccess + ", expected [" + success + "]");
            }
            for (String code : wanted.subList(1, wanted.size())) {
                if (!op.path("responses").has(code)) {
                    problems.add(name + ": missing " + code);
                }
            }
        });

        assertThat(problems).isEmpty();
    }
}
