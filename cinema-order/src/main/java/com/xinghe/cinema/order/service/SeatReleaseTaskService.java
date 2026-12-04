package com.xinghe.cinema.order.service;

import com.xinghe.cinema.order.entity.SeatReleaseTask;
import com.xinghe.cinema.order.mapper.SeatReleaseTaskMapper;
import com.xinghe.cinema.order.support.SeatSupport;
import com.xinghe.cinema.ticket.service.TicketService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Persistent compensation for failed Redis seat releases.
 */
@Slf4j
@Service
public class SeatReleaseTaskService {

    public static final String SOURCE_ORDER = "ORDER";
    public static final String SOURCE_CHANGE = "CHANGE";
    public static final String SOURCE_CHANGE_ROLLBACK = "CHANGE_ROLLBACK";
    public static final String SOURCE_REFUND = "REFUND";
    public static final String SOURCE_LOCK_ROLLBACK = "LOCK_ROLLBACK";

    private static final int MAX_RETRIES = 20;

    private final SeatReleaseTaskMapper taskMapper;
    private final TicketService ticketService;

    public SeatReleaseTaskService(SeatReleaseTaskMapper taskMapper, TicketService ticketService) {
        this.taskMapper = taskMapper;
        this.ticketService = ticketService;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void enqueue(String sourceType, Long sourceId, String orderNo, Long sessionId, Long hallId,
                        List<Long> seatIds, String error) {
        if (seatIds == null || seatIds.isEmpty()) {
            return;
        }
        String joined = seatIds.stream().map(String::valueOf).reduce((a, b) -> a + "," + b).orElse("");
        String message = truncate(error, 500);
        SeatReleaseTask existing = taskMapper.findBySource(sourceType, sourceId);
        if (existing != null) {
            taskMapper.reset(existing.getId(), message);
            return;
        }
        SeatReleaseTask task = new SeatReleaseTask();
        task.setSourceType(sourceType);
        task.setSourceId(sourceId);
        task.setOrderNo(orderNo == null ? sourceType + "-" + sourceId : orderNo);
        task.setSessionId(sessionId);
        task.setHallId(hallId);
        task.setSeatIds(joined);
        task.setStatus(0);
        task.setRetries(0);
        task.setNextRetryAt(LocalDateTime.now());
        task.setLastError(message);
        task.setCreatedAt(LocalDateTime.now());
        task.setUpdatedAt(LocalDateTime.now());
        taskMapper.insert(task);
        log.warn("已登记座位释放补偿任务 source={}:{} seats={}", sourceType, sourceId, joined);
    }

    public int processDue(int limit) {
        List<SeatReleaseTask> tasks = taskMapper.findDue(limit);
        int fixed = 0;
        for (SeatReleaseTask task : tasks) {
            if (execute(task)) {
                fixed++;
            }
        }
        return fixed;
    }

    public boolean execute(SeatReleaseTask task) {
        try {
            ticketService.releaseSeats(task.getSessionId(), task.getHallId(), SeatSupport.parseIds(task.getSeatIds()));
            taskMapper.markSuccess(task.getId());
            log.info("座位释放补偿成功 taskId={} source={}:{}", task.getId(), task.getSourceType(), task.getSourceId());
            return true;
        } catch (Exception e) {
            int retries = (task.getRetries() == null ? 0 : task.getRetries()) + 1;
            int status = retries >= MAX_RETRIES ? 2 : 0;
            long delaySeconds = Math.min(900L, 5L * (1L << Math.min(retries - 1, 7)));
            taskMapper.markFailure(task.getId(), status, retries,
                    LocalDateTime.now().plusSeconds(delaySeconds), truncate(e.getMessage(), 500));
            log.error("座位释放补偿失败 taskId={} retries={}", task.getId(), retries, e);
            return false;
        }
    }

    public boolean isPending(Long sourceId) {
        SeatReleaseTask task = taskMapper.findBySource(SOURCE_ORDER, sourceId);
        return task != null && task.getStatus() != null && task.getStatus() == 0;
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return "unknown";
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
