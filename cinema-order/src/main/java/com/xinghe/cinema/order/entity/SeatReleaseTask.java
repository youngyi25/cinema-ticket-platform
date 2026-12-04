package com.xinghe.cinema.order.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * Durable compensation task for Redis seat release failures.
 */
@Data
@TableName("seat_release_task")
public class SeatReleaseTask {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String sourceType;

    private Long sourceId;

    private String orderNo;

    private Long sessionId;

    private Long hallId;

    private String seatIds;

    /** 0 pending, 1 success, 2 exhausted. */
    private Integer status;

    private Integer retries;

    private LocalDateTime nextRetryAt;

    private String lastError;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
