package com.nounou.autograder.common.exception;

import com.nounou.autograder.common.web.TraceIdFilter;
import com.nounou.autograder.security.JwtAuthenticationFilter;
import com.nounou.autograder.security.SecurityConfig;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityFilterAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
        controllers = GlobalExceptionHandlerTest.DummyErrorController.class,
        excludeAutoConfiguration = {SecurityAutoConfiguration.class, SecurityFilterAutoConfiguration.class},
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.ASSIGNABLE_TYPE,
                classes = {SecurityConfig.class, JwtAuthenticationFilter.class})
)
@Import({GlobalExceptionHandler.class, TraceIdFilter.class, GlobalExceptionHandlerTest.DummyErrorController.class})
@ActiveProfiles("test")
class GlobalExceptionHandlerTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void returnsProblemDetailWithTraceIdOnResourceNotFound() throws Exception {
        mockMvc.perform(get("/test-errors/not-found").header(TraceIdFilter.TRACE_ID_HEADER, "trace-abc-123"))
                .andExpect(status().isNotFound())
                .andExpect(header().string(TraceIdFilter.TRACE_ID_HEADER, "trace-abc-123"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Ressource introuvable"))
                .andExpect(jsonPath("$.detail").value("Cours introuvable"))
                .andExpect(jsonPath("$.traceId").value("trace-abc-123"))
                .andExpect(jsonPath("$.timestamp").value(notNullValue()));
    }

    @Test
    void returnsProblemDetailWithFieldErrorsOnValidationFailure() throws Exception {
        mockMvc.perform(post("/test-errors/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Erreur de validation"))
                .andExpect(jsonPath("$.detail").value("Les données fournies ne sont pas valides."))
                .andExpect(jsonPath("$.errors.name").value("Le nom est obligatoire"))
                .andExpect(jsonPath("$.traceId").value(notNullValue()));
    }

    @Test
    void hidesTechnicalDetailsOnUnexpectedInternalError() throws Exception {
        mockMvc.perform(get("/test-errors/internal"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Erreur interne du serveur"))
                .andExpect(jsonPath("$.traceId").value(notNullValue()))
                .andExpect(content().string(not(containsString("Secret internal SQL details"))))
                .andExpect(content().string(not(containsString("IllegalStateException"))));
    }

    @RestController
    @RequestMapping("/test-errors")
    static class DummyErrorController {

        @GetMapping("/not-found")
        public void notFound() {
            throw new ResourceNotFoundException("Cours introuvable");
        }

        @PostMapping("/validate")
        public void validate(@Valid @RequestBody SampleRequest body) {
        }

        @GetMapping("/internal")
        public void internal() {
            throw new IllegalStateException("Secret internal SQL details");
        }
    }

    record SampleRequest(@NotBlank(message = "Le nom est obligatoire") String name) {
    }
}
