package com.xinghe.cinema.order.dto;

import lombok.Data;

@Data
public class RepairRequest {

    /** PAID_WITHOUT_TICKET / OVERDUE_ORDER / SEAT_RELEASE / CHANGE_SEAT_LEAK / BITMAP_REBUILD. */
    private String type;
    private String orderNo;
    private Long taskId;
}
