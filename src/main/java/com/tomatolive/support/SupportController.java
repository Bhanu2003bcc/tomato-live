package com.tomatolive.support;

import com.tomatolive.common.security.CurrentUser;
import com.tomatolive.support.SupportDtos.AskRequest;
import com.tomatolive.support.SupportDtos.AskResponse;
import com.tomatolive.support.SupportDtos.DelaysResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping({"/api/v1/support", "/api/support"})
@Tag(name = "Support")
class SupportController {

    private final SupportService support;

    SupportController(SupportService support) {
        this.support = support;
    }

    @PostMapping("/ask")
    @Operation(summary = "Ask where an order is or why it is late (its customer)", description = """
            Answers come from recorded order data. `status` is always the order's real status. `answered_by` is
            AI when a language model wrote the text, or TEMPLATE when it did not.""")
    AskResponse ask(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody AskRequest request) {
        return support.ask(CurrentUser.from(jwt), request);
    }

    @GetMapping("/delays")
    @Operation(summary = "Late orders by category (admin)", description = """
            Covers orders placed in the last `hours`. Categories come from fixed rules over recorded times, not
            from AI. TRAFFIC_DELAY is never reported, because nothing measures traffic.""")
    DelaysResponse delays(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "24") @Min(1) @Max(168) int hours) {
        return support.delays(CurrentUser.from(jwt), hours);
    }
}
