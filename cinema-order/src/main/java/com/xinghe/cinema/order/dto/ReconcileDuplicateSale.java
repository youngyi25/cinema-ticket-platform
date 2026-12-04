package com.xinghe.cinema.order.dto;

import lombok.Data;

@Data
public class ReconcileDuplicateSale {

    private Long sessionId;
    private Long seatId;
    private Integer saleCount;
}
