package com.xinghe.cinema.order.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Data
public class AdminDashboardVO {

    private long orderCount;
    private long paidOrderCount;
    private BigDecimal grossIncome;
    private BigDecimal refundAmount;
    private long todaySessionCount;
    private long pendingReleaseTasks;
    private long pendingRefundRecords;
    private long todayOrderCount;
    private BigDecimal todayIncome;
    private BigDecimal averageOrderValue;
    private long futureSevenDaySessionCount;
    private long cinemaCount;
    private long hallCount;
    private long movieCount;
    private List<TrendPoint> dailyTrend;
    private List<StatusCount> statusDistribution;
    private boolean reconcileHealthy;
    private LocalDateTime generatedAt;

    @Data
    public static class TrendPoint {
        private LocalDate date;
        private long orderCount;
        private BigDecimal income;
    }

    @Data
    public static class StatusCount {
        private int status;
        private String label;
        private long count;
    }
}
