package com.xinghe.cinema.order.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class ReconcileIssue {

    private String severity;
    private String type;
    private String orderNo;
    private String affectedId;
    private String reason;
    private String repairType;
}
