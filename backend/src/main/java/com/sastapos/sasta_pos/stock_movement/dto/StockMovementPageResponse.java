package com.sastapos.sasta_pos.stock_movement.dto;

import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.domain.Page;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class StockMovementPageResponse {

    private List<StockMovementListItemDTO> content;
    private int page;
    private int size;
    private long totalElements;
    private int totalPages;

    public static StockMovementPageResponse of(final Page<StockMovementListItemDTO> page) {
        return new StockMovementPageResponse(
                page.getContent(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages()
        );
    }
}

