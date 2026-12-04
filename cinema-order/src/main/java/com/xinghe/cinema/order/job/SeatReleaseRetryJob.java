package com.xinghe.cinema.order.job;

import com.xinghe.cinema.order.props.OrderProperties;
import com.xinghe.cinema.order.service.SeatReleaseTaskService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class SeatReleaseRetryJob {

    private final SeatReleaseTaskService releaseTaskService;
    private final OrderProperties properties;

    public SeatReleaseRetryJob(SeatReleaseTaskService releaseTaskService, OrderProperties properties) {
        this.releaseTaskService = releaseTaskService;
        this.properties = properties;
    }

    @Scheduled(fixedDelay = 30_000, initialDelay = 15_000)
    public void retry() {
        if (properties.isSweepEnabled()) {
            releaseTaskService.processDue(properties.getJobBatchSize());
        }
    }
}
