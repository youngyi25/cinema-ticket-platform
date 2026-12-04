package com.xinghe.cinema.order.service;

import com.xinghe.cinema.order.dto.ReconcileDuplicateSale;
import com.xinghe.cinema.order.dto.ReconcileIssue;
import com.xinghe.cinema.order.dto.ReconcileReport;
import com.xinghe.cinema.order.entity.ChangeRecord;
import com.xinghe.cinema.order.entity.Order;
import com.xinghe.cinema.order.entity.SeatReleaseTask;
import com.xinghe.cinema.order.mapper.ChangeRecordMapper;
import com.xinghe.cinema.order.mapper.ReconcileMapper;
import com.xinghe.cinema.order.mapper.SeatReleaseTaskMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 对账检查（文档 8.2）。正常运行时三项必须为 0 / 空。
 */
@Service
public class ReconcileService {

    private final ReconcileMapper reconcileMapper;
    private final ChangeRecordMapper changeRecordMapper;
    private final SeatReleaseTaskMapper seatReleaseTaskMapper;

    public ReconcileService(ReconcileMapper reconcileMapper, ChangeRecordMapper changeRecordMapper,
                            SeatReleaseTaskMapper seatReleaseTaskMapper) {
        this.reconcileMapper = reconcileMapper;
        this.changeRecordMapper = changeRecordMapper;
        this.seatReleaseTaskMapper = seatReleaseTaskMapper;
    }

    public Map<String, Object> check() {
        Map<String, Object> r = new LinkedHashMap<>();
        int dup = reconcileMapper.countDuplicateSales();
        List<Long> paidWithoutTicket = reconcileMapper.paidWithoutTicket();
        int overdue = reconcileMapper.countOverdueUnreleased();

        r.put("duplicateSales", dup);
        r.put("paidWithoutTicket", paidWithoutTicket);
        r.put("overdueUnreleased", overdue);
        r.put("healthy", dup == 0 && paidWithoutTicket.isEmpty() && overdue == 0);
        return r;
    }

    public ReconcileReport inspect() {
        List<ReconcileIssue> issues = new ArrayList<>();
        List<ReconcileDuplicateSale> duplicateSales = reconcileMapper.findDuplicateSales();
        for (ReconcileDuplicateSale sale : duplicateSales) {
            issues.add(new ReconcileIssue("CRITICAL", "DUPLICATE_SALE", null,
                    "session=" + sale.getSessionId() + ",seat=" + sale.getSeatId(),
                    "同一场次同一座位存在 " + sale.getSaleCount() + " 张有效票", null));
        }

        List<Order> paidWithoutTicket = reconcileMapper.findPaidWithoutTicket();
        for (Order order : paidWithoutTicket) {
            issues.add(new ReconcileIssue("CRITICAL", "PAID_WITHOUT_TICKET", order.getOrderNo(),
                    String.valueOf(order.getId()), "订单已支付但未生成票根", "PAID_WITHOUT_TICKET"));
        }

        List<Order> overdueOrders = reconcileMapper.findOverdueUnreleased();
        for (Order order : overdueOrders) {
            issues.add(new ReconcileIssue("WARNING", "OVERDUE_UNRELEASED", order.getOrderNo(),
                    String.valueOf(order.getId()), "订单已超过锁座时间但未释放", "OVERDUE_ORDER"));
        }

        List<ChangeRecord> leakedChanges = changeRecordMapper.findUnreleased();
        for (ChangeRecord record : leakedChanges) {
            issues.add(new ReconcileIssue("WARNING", "CHANGE_SEAT_LEAK", record.getOrderNo(),
                    String.valueOf(record.getId()), "改签旧座位尚未释放", "CHANGE_SEAT_LEAK"));
        }

        List<SeatReleaseTask> failedTasks = seatReleaseTaskMapper.listPending(100).stream()
                .filter(task -> task.getRetries() != null && task.getRetries() > 0)
                .toList();
        for (SeatReleaseTask task : failedTasks) {
            issues.add(new ReconcileIssue("CRITICAL", "SEAT_RELEASE_FAILED", task.getOrderNo(),
                    String.valueOf(task.getId()), "座位释放补偿任务重试中：" + task.getLastError(),
                    "SEAT_RELEASE"));
        }

        Map<String, Integer> counts = new LinkedHashMap<>();
        counts.put("duplicateSales", duplicateSales.size());
        counts.put("paidWithoutTicket", paidWithoutTicket.size());
        counts.put("overdueUnreleased", overdueOrders.size());
        counts.put("changeSeatLeaks", leakedChanges.size());
        counts.put("failedReleaseTasks", failedTasks.size());

        ReconcileReport report = new ReconcileReport();
        report.setHealthy(issues.isEmpty());
        report.setCheckedAt(LocalDateTime.now());
        report.setCounts(counts);
        report.setIssues(issues);
        return report;
    }
}
