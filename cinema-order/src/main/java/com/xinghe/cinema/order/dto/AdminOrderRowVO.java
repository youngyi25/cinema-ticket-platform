package com.xinghe.cinema.order.dto;

import com.xinghe.cinema.common.enums.OrderStatus;
import com.xinghe.cinema.order.entity.Order;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
public class AdminOrderRowVO {

    private Long id;
    private String orderNo;
    private Long memberId;
    private Long sessionId;
    private String seatLabels;
    private BigDecimal payAmount;
    private Integer status;
    private String statusDesc;
    private LocalDateTime createdAt;
    private LocalDateTime paidAt;
    private LocalDateTime lockExpireAt;
    private String movieName;
    private String cinemaName;
    private String hallName;
    private LocalDateTime startTime;

    public static AdminOrderRowVO of(Order order) {
        AdminOrderRowVO vo = new AdminOrderRowVO();
        vo.setId(order.getId());
        vo.setOrderNo(order.getOrderNo());
        vo.setMemberId(order.getMemberId());
        vo.setSessionId(order.getSessionId());
        vo.setSeatLabels(order.getSeatLabels());
        vo.setPayAmount(order.getPayAmount());
        vo.setStatus(order.getStatus());
        vo.setStatusDesc(OrderStatus.of(order.getStatus()).getDesc());
        vo.setCreatedAt(order.getCreatedAt());
        vo.setPaidAt(order.getPaidAt());
        vo.setLockExpireAt(order.getLockExpireAt());
        return vo;
    }
}
