package com.xinghe.cinema.order.dto;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class RepairResult {

    private String type;
    private int repaired;
    private int failed;
    private String message;
    private LocalDateTime executedAt;
}
