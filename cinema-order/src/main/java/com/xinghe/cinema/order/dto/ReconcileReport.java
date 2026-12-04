package com.xinghe.cinema.order.dto;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Data
public class ReconcileReport {

    private boolean healthy;
    private LocalDateTime checkedAt;
    private Map<String, Integer> counts;
    private List<ReconcileIssue> issues;
}
