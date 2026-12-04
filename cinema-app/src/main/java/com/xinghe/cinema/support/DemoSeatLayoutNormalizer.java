package com.xinghe.cinema.support;

import com.xinghe.cinema.cinema.entity.Hall;
import com.xinghe.cinema.cinema.entity.Seat;
import com.xinghe.cinema.cinema.mapper.HallMapper;
import com.xinghe.cinema.cinema.service.HallService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Applies the curated demonstration seat layouts to existing local databases.
 *
 * <p>Referenced seat IDs are preserved by {@link HallService#synchronizeSeatLayout}
 * so this migration is safe for local orders and tickets created before the
 * layout was improved.</p>
 */
@Slf4j
@Order(4)
@Component
public class DemoSeatLayoutNormalizer implements ApplicationRunner {

    private final HallMapper hallMapper;
    private final HallService hallService;

    @Value("${cinema.demo-data.enabled:true}")
    private boolean enabled;

    public DemoSeatLayoutNormalizer(HallMapper hallMapper, HallService hallService) {
        this.hallMapper = hallMapper;
        this.hallService = hallService;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!enabled) {
            log.info("演示影厅座位布局升级已禁用");
            return;
        }
        List<Hall> halls = hallMapper.selectList(null);
        log.info("开始检查演示影厅座位布局，共 {} 个影厅", halls.size());
        for (DemoSeatLayoutCatalog.Profile profile : DemoSeatLayoutCatalog.all()) {
            Hall hall = halls.stream()
                    .filter(candidate -> Objects.equals(candidate.getName(), profile.hallName()))
                    .filter(candidate -> Objects.equals(candidate.getHallType(), profile.hallType()))
                    .findFirst()
                    .orElse(null);
            if (hall == null) {
                log.warn("未找到演示影厅布局目标: {} (type={})", profile.hallName(), profile.hallType());
                continue;
            }
            String before = seatSignature(hallService.listSeats(hall.getId()));
            hallService.synchronizeSeatLayout(hall.getId(), profile.layout());
            String after = seatSignature(hallService.listSeats(hall.getId()));
            if (!before.equals(after)) {
                log.info("演示影厅座位布局已升级: {} ({} 个座位)", hall.getName(), hallService.listSeats(hall.getId()).size());
            }
        }
    }

    private String seatSignature(List<Seat> seats) {
        return seats.stream()
                .sorted(Comparator.comparing(Seat::getRowNo).thenComparing(Seat::getColNo))
                .map(seat -> seat.getRowNo() + ":" + seat.getColNo() + ":"
                        + seat.getSeatType() + ":" + seat.getAreaCode())
                .reduce("", (left, right) -> left + "|" + right);
    }
}
