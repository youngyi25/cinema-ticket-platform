package com.xinghe.cinema.order.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.xinghe.cinema.cinema.entity.Cinema;
import com.xinghe.cinema.cinema.entity.Hall;
import com.xinghe.cinema.cinema.service.CinemaService;
import com.xinghe.cinema.cinema.service.HallService;
import com.xinghe.cinema.common.exception.BizException;
import com.xinghe.cinema.movie.entity.Movie;
import com.xinghe.cinema.movie.service.MovieService;
import com.xinghe.cinema.order.dto.AdminDashboardVO;
import com.xinghe.cinema.order.dto.AdminOrderRowVO;
import com.xinghe.cinema.order.dto.PageResult;
import com.xinghe.cinema.order.dto.ReconcileReport;
import com.xinghe.cinema.order.dto.RepairRequest;
import com.xinghe.cinema.order.dto.RepairResult;
import com.xinghe.cinema.order.entity.Order;
import com.xinghe.cinema.order.entity.RefundRecord;
import com.xinghe.cinema.order.entity.SeatReleaseTask;
import com.xinghe.cinema.order.mapper.OrderMapper;
import com.xinghe.cinema.order.mapper.RefundRecordMapper;
import com.xinghe.cinema.order.mapper.SeatReleaseTaskMapper;
import com.xinghe.cinema.payment.callback.PaymentCallbackHandler;
import com.xinghe.cinema.schedule.entity.Session;
import com.xinghe.cinema.schedule.mapper.SessionMapper;
import com.xinghe.cinema.schedule.service.SessionService;
import com.xinghe.cinema.ticket.service.BitmapRebuildService;
import com.xinghe.cinema.ticket.service.TicketService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Admin reporting and reconciliation operations.
 */
@Slf4j
@Service
public class AdminOrderService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<Integer> INCOME_STATUSES = Set.of(20, 30, 40, 70);
    private static final Map<Integer, String> ORDER_STATUS_LABELS = Map.of(
            10, "待支付",
            20, "已支付",
            30, "已出票",
            40, "已观影",
            50, "退票中",
            60, "已退票",
            70, "已改签",
            90, "已取消"
    );

    private final OrderMapper orderMapper;
    private final RefundRecordMapper refundRecordMapper;
    private final SeatReleaseTaskMapper seatReleaseTaskMapper;
    private final SessionMapper sessionMapper;
    private final SessionService sessionService;
    private final HallService hallService;
    private final CinemaService cinemaService;
    private final MovieService movieService;
    private final OrderService orderService;
    private final OrderPaymentCallbackService paymentCallbackService;
    private final OrderChangeService orderChangeService;
    private final SeatReleaseTaskService seatReleaseTaskService;
    private final BitmapRebuildService bitmapRebuildService;
    private final TicketService ticketService;
    private final ReconcileService reconcileService;

    public AdminOrderService(OrderMapper orderMapper,
                             RefundRecordMapper refundRecordMapper,
                             SeatReleaseTaskMapper seatReleaseTaskMapper,
                             SessionMapper sessionMapper,
                             SessionService sessionService,
                             HallService hallService,
                             CinemaService cinemaService,
                             MovieService movieService,
                             OrderService orderService,
                             OrderPaymentCallbackService paymentCallbackService,
                             OrderChangeService orderChangeService,
                             SeatReleaseTaskService seatReleaseTaskService,
                             BitmapRebuildService bitmapRebuildService,
                             TicketService ticketService,
                             ReconcileService reconcileService) {
        this.orderMapper = orderMapper;
        this.refundRecordMapper = refundRecordMapper;
        this.seatReleaseTaskMapper = seatReleaseTaskMapper;
        this.sessionMapper = sessionMapper;
        this.sessionService = sessionService;
        this.hallService = hallService;
        this.cinemaService = cinemaService;
        this.movieService = movieService;
        this.orderService = orderService;
        this.paymentCallbackService = paymentCallbackService;
        this.orderChangeService = orderChangeService;
        this.seatReleaseTaskService = seatReleaseTaskService;
        this.bitmapRebuildService = bitmapRebuildService;
        this.ticketService = ticketService;
        this.reconcileService = reconcileService;
    }

    public AdminDashboardVO dashboard() {
        ReconcileReport report = reconcileService.inspect();
        LocalDate today = LocalDate.now();
        LocalDateTime todayStart = today.atStartOfDay();
        LocalDateTime tomorrowStart = today.plusDays(1).atStartOfDay();
        LocalDateTime trendStart = today.minusDays(6).atStartOfDay();
        LocalDateTime now = LocalDateTime.now();

        List<Order> recentOrders = orderMapper.selectList(Wrappers.<Order>lambdaQuery()
                .ge(Order::getCreatedAt, trendStart)
                .lt(Order::getCreatedAt, tomorrowStart));
        List<Order> todayOrders = recentOrders.stream()
                .filter(order -> order.getCreatedAt() != null && !order.getCreatedAt().isBefore(todayStart))
                .toList();
        List<Order> statusOrders = orderMapper.selectList(Wrappers.<Order>lambdaQuery()
                .select(Order::getStatus));

        AdminDashboardVO vo = new AdminDashboardVO();
        vo.setOrderCount(orderMapper.selectCount(null));
        vo.setPaidOrderCount(orderMapper.countPaidOrders());
        vo.setGrossIncome(nvl(orderMapper.sumGrossIncome()));
        vo.setRefundAmount(nvl(refundRecordMapper.sumCompletedRefundAmount()));
        vo.setTodaySessionCount(sessionMapper.countBetween(
                todayStart, tomorrowStart));
        vo.setTodayOrderCount(todayOrders.size());
        vo.setTodayIncome(sumIncome(todayOrders));
        vo.setAverageOrderValue(averageOrderValue(vo.getGrossIncome(), vo.getPaidOrderCount()));
        vo.setFutureSevenDaySessionCount(sessionMapper.countBetween(
                now, today.plusDays(7).atStartOfDay()));
        vo.setCinemaCount(cinemaService.listAll().size());
        vo.setHallCount(hallService.countAll());
        vo.setMovieCount(movieService.listAll().size());
        vo.setDailyTrend(buildDailyTrend(recentOrders, today));
        vo.setStatusDistribution(buildStatusDistribution(statusOrders));
        vo.setPendingReleaseTasks(seatReleaseTaskMapper.countPending());
        vo.setPendingRefundRecords(refundRecordMapper.countPending());
        vo.setReconcileHealthy(report.isHealthy());
        vo.setGeneratedAt(now);
        return vo;
    }

    private List<AdminDashboardVO.TrendPoint> buildDailyTrend(List<Order> orders, LocalDate today) {
        Map<LocalDate, List<Order>> ordersByDate = orders.stream()
                .filter(order -> order.getCreatedAt() != null)
                .collect(Collectors.groupingBy(order -> order.getCreatedAt().toLocalDate()));
        List<AdminDashboardVO.TrendPoint> trend = new ArrayList<>(7);
        for (int offset = 6; offset >= 0; offset--) {
            LocalDate date = today.minusDays(offset);
            List<Order> dailyOrders = ordersByDate.getOrDefault(date, List.of());
            AdminDashboardVO.TrendPoint point = new AdminDashboardVO.TrendPoint();
            point.setDate(date);
            point.setOrderCount(dailyOrders.size());
            point.setIncome(sumIncome(dailyOrders));
            trend.add(point);
        }
        return trend;
    }

    private List<AdminDashboardVO.StatusCount> buildStatusDistribution(List<Order> orders) {
        Map<Integer, Long> counts = orders.stream()
                .map(Order::getStatus)
                .filter(status -> status != null)
                .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
        List<AdminDashboardVO.StatusCount> distribution = new ArrayList<>();
        for (Map.Entry<Integer, String> entry : ORDER_STATUS_LABELS.entrySet()) {
            AdminDashboardVO.StatusCount item = new AdminDashboardVO.StatusCount();
            item.setStatus(entry.getKey());
            item.setLabel(entry.getValue());
            item.setCount(counts.getOrDefault(entry.getKey(), 0L));
            distribution.add(item);
        }
        distribution.sort((left, right) -> Integer.compare(left.getStatus(), right.getStatus()));
        return distribution;
    }

    private BigDecimal sumIncome(List<Order> orders) {
        return orders.stream()
                .filter(order -> INCOME_STATUSES.contains(order.getStatus()))
                .map(Order::getPayAmount)
                .filter(value -> value != null)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal averageOrderValue(BigDecimal income, long paidOrderCount) {
        if (paidOrderCount <= 0 || income == null || income.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return income.divide(BigDecimal.valueOf(paidOrderCount), 2, RoundingMode.HALF_UP);
    }

    public PageResult<AdminOrderRowVO> orders(Integer status, Long memberId, String keyword,
                                              int page, int size) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        String safeKeyword = trimToNull(keyword);
        int offset = (safePage - 1) * safeSize;
        List<Order> orders = orderMapper.adminPage(status, memberId, safeKeyword, safeSize, offset);
        long total = orderMapper.adminCount(status, memberId, safeKeyword);
        List<AdminOrderRowVO> rows = new ArrayList<>(orders.size());
        for (Order order : orders) {
            rows.add(toRow(order));
        }
        return PageResult.of(rows, total, safePage, safeSize);
    }

    public PageResult<RefundRecord> refunds(Integer status, String keyword, int page, int size) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        String safeKeyword = trimToNull(keyword);
        int offset = (safePage - 1) * safeSize;
        List<RefundRecord> rows = refundRecordMapper.adminPage(status, safeKeyword, safeSize, offset);
        long total = refundRecordMapper.adminCount(status, safeKeyword);
        return PageResult.of(rows, total, safePage, safeSize);
    }

    public ReconcileReport issues() {
        return reconcileService.inspect();
    }

    public RepairResult repair(RepairRequest request) {
        String type = request == null ? null : trimToNull(request.getType());
        if (type == null) {
            throw new BizException(400, "修复类型不能为空");
        }
        type = type.toUpperCase(Locale.ROOT);
        RepairResult result = new RepairResult();
        result.setType(type);
        result.setExecutedAt(LocalDateTime.now());

        try {
            switch (type) {
                case "PAID_WITHOUT_TICKET" -> repairTicket(result, request.getOrderNo());
                case "OVERDUE_ORDER" -> repairOverdue(result, request.getOrderNo());
                case "SEAT_RELEASE" -> repairReleaseTask(result, request.getTaskId());
                case "CHANGE_SEAT_LEAK" -> {
                    int fixed = orderChangeService.repairLeakedOldSeats();
                    result.setRepaired(fixed);
                    result.setMessage("已补清 " + fixed + " 条改签座位泄漏记录");
                }
                case "BITMAP_REBUILD" -> repairBitmap(result);
                default -> fail(result, "不支持的修复类型: " + type);
            }
        } catch (RuntimeException e) {
            log.error("管理端修复执行失败 type={}", type, e);
            fail(result, e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
        }
        return result;
    }

    private void repairTicket(RepairResult result, String orderNo) {
        if (orderNo == null || orderNo.isBlank()) {
            fail(result, "出票修复需要 orderNo");
            return;
        }
        Order order = orderService.getByOrderNo(orderNo);
        PaymentCallbackHandler.CallbackResult callback =
                paymentCallbackService.repairPaidWithoutTicket(orderNo);
        int ticketCount = ticketService.listByOrder(order.getId()).size();
        if (callback.success() && ticketCount > 0) {
            result.setRepaired(1);
            result.setMessage("订单已重新驱动出票，共 " + ticketCount + " 张票");
        } else {
            fail(result, callback.message() + "，当前票数 " + ticketCount);
        }
    }

    private void repairOverdue(RepairResult result, String orderNo) {
        if (orderNo == null || orderNo.isBlank()) {
            fail(result, "超时释放修复需要 orderNo");
            return;
        }
        if (orderService.releaseIfExpired(orderNo)) {
            result.setRepaired(1);
            result.setMessage("订单已释放并登记座位清理");
        } else {
            fail(result, "订单状态已变化、尚未到期或已被其他任务释放");
        }
    }

    private void repairReleaseTask(RepairResult result, Long taskId) {
        if (taskId == null) {
            fail(result, "座位释放修复需要 taskId");
            return;
        }
        SeatReleaseTask task = seatReleaseTaskMapper.selectById(taskId);
        if (task == null) {
            fail(result, "补偿任务不存在: " + taskId);
            return;
        }
        if (task.getStatus() != null && task.getStatus() == 1) {
            result.setMessage("补偿任务已成功，无需重复执行");
            return;
        }
        if (seatReleaseTaskService.execute(task)) {
            result.setRepaired(1);
            result.setMessage("座位释放补偿执行成功");
        } else {
            fail(result, "座位释放补偿仍失败，已刷新重试时间");
        }
    }

    private void repairBitmap(RepairResult result) {
        BitmapRebuildService.RebuildResult rebuild = bitmapRebuildService.rebuildAll();
        result.setRepaired(Math.max(rebuild.sessions() - rebuild.failedSessionIds().size(), 0));
        result.setFailed(rebuild.failedSessionIds().size());
        result.setMessage("Bitmap 重建完成：场次 " + rebuild.sessions()
                + "，座位 " + rebuild.seats() + "，失败场次 " + rebuild.failedSessionIds());
    }

    private AdminOrderRowVO toRow(Order order) {
        AdminOrderRowVO row = AdminOrderRowVO.of(order);
        try {
            Session session = sessionService.getRequired(order.getSessionId());
            Hall hall = hallService.getRequired(session.getHallId());
            Cinema cinema = cinemaService.getRequired(session.getCinemaId());
            Movie movie = movieService.getRequired(session.getMovieId());
            row.setStartTime(session.getStartTime());
            row.setHallName(hall.getName());
            row.setCinemaName(cinema.getName());
            row.setMovieName(movie.getName());
        } catch (RuntimeException e) {
            log.warn("管理端订单展示信息补全失败 orderNo={}: {}", order.getOrderNo(), e.getMessage());
        }
        return row;
    }

    private void fail(RepairResult result, String message) {
        result.setFailed(1);
        result.setMessage(message);
    }

    private BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
