package com.tomatolive.restaurant;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

final class MenuDtos {

    private MenuDtos() {
    }

    record AddItemRequest(
            @NotBlank @Size(max = 100) String name,
            @NotNull @DecimalMin("0.01") @Digits(integer = 6, fraction = 2) BigDecimal price) {
    }

    record ItemResponse(UUID id, String name, BigDecimal price) {

        static ItemResponse of(MenuItem item) {
            return new ItemResponse(item.getId(), item.getName(), item.getPrice());
        }
    }

    record MenuResponse(List<ItemResponse> items) {
    }
}
