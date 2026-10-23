package com.chronicles.exception;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Erros do cliente que o Spring já classifica não podem virar 500 (IN-02). */
class GlobalExceptionHandlerTest {

    @RestController
    static class StubController {

        @PostMapping("/stub/upload")
        public String upload(@RequestPart("file") MultipartFile file) {
            return "ok";
        }

        @PostMapping("/stub/too-large")
        public String tooLarge() {
            throw new MaxUploadSizeExceededException(5L * 1024 * 1024);
        }

        @GetMapping("/stub/full")
        public String full() {
            throw new CodedResponseStatusException(HttpStatus.CONFLICT, "Campanha cheia.", CodedResponseStatusException.CAMPAIGN_FULL);
        }

        @GetMapping("/stub/boom")
        public String boom() {
            throw new IllegalStateException("segredo interno");
        }
    }

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new StubController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("missing multipart part is a 400, not a 500")
    void shouldAnswer400ForMissingMultipartPart() throws Exception {
        mockMvc.perform(multipart("/stub/upload"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("upload over the limit is a 413 with a ProblemDetail")
    void shouldAnswer413ForOversizedUpload() throws Exception {
        mockMvc.perform(multipart("/stub/too-large"))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.status").value(413));
    }

    @Test
    @DisplayName("a wrong method is still a 405 (existing allowlist)")
    void shouldKeep405() throws Exception {
        mockMvc.perform(get("/stub/upload"))
                .andExpect(status().isMethodNotAllowed());
    }

    @Test
    @DisplayName("a coded 409 carries the stable code next to the message (IN-04)")
    void shouldExposeStableCode() throws Exception {
        mockMvc.perform(get("/stub/full"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Campanha cheia."))
                .andExpect(jsonPath("$.code").value("CAMPAIGN_FULL"));
    }

    @Test
    @DisplayName("an unexpected exception is a 500 that does not leak its message")
    void shouldHideMessageOfUnexpectedException() throws Exception {
        mockMvc.perform(get("/stub/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.detail").value("Ocorreu um erro interno inesperado"));
    }
}
