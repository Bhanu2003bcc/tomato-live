package com.tomatolive.eval;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tomatolive.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "tomato.eval.enabled=false")
class EvalDisabledTest extends IntegrationTest {

    @Test
    void hookDoesNotExistWhenDisabled() throws Exception {
        mvc.perform(post("/api/eval/actors").contentType(MediaType.APPLICATION_JSON)
                .content(EvalActorsTest.BRIEF_REQUEST)).andExpect(status().isNotFound());
    }
}
