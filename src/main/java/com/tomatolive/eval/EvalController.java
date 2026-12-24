package com.tomatolive.eval;

import com.tomatolive.eval.EvalDtos.ActorsRequest;
import com.tomatolive.eval.EvalDtos.ActorsResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Hands out tokens without a login, so it exists only when EVAL_ENABLED=true. */
@RestController
@ConditionalOnProperty(name = "tomato.eval.enabled", havingValue = "true")
@Tag(name = "Evaluation")
@SecurityRequirements
class EvalController {

    private final EvalService eval;

    EvalController(EvalService eval) {
        this.eval = eval;
    }

    @PostMapping("/api/eval/actors")
    ActorsResponse createActors(@Valid @RequestBody ActorsRequest request) {
        return eval.createActors(request);
    }
}
