package com.xinghe.cinema.ticket.service;

import com.xinghe.cinema.cinema.entity.Hall;
import com.xinghe.cinema.cinema.entity.Seat;
import com.xinghe.cinema.cinema.service.HallService;
import com.xinghe.cinema.cinema.service.SeatQueryService;
import com.xinghe.cinema.common.enums.SeatStatus;
import com.xinghe.cinema.common.enums.SeatType;
import com.xinghe.cinema.common.redis.SeatBitmapRedis;
import com.xinghe.cinema.schedule.entity.Session;
import com.xinghe.cinema.schedule.service.PricingService;
import com.xinghe.cinema.schedule.service.SessionService;
import com.xinghe.cinema.ticket.dto.SeatItemVO;
import com.xinghe.cinema.ticket.dto.SeatMapVO;
import com.xinghe.cinema.ticket.dto.SeatRowVO;
import com.xinghe.cinema.ticket.mapper.TicketMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SeatMapServiceTest {

    @Mock
    private SeatBitmapRedis bitmapRedis;
    @Mock
    private TicketMapper ticketMapper;
    @Mock
    private SessionService sessionService;
    @Mock
    private HallService hallService;
    @Mock
    private SeatQueryService seatQueryService;
    @Mock
    private PricingService pricingService;

    private SeatMapService seatMapService;
    private Hall hall;

    @BeforeEach
    void setUp() {
        seatMapService = new SeatMapService(
                bitmapRedis, ticketMapper, sessionService, hallService, seatQueryService, pricingService);
        Session session = new Session();
        session.setId(101L);
        session.setHallId(9L);
        session.setBasePrice(new BigDecimal("45.00"));
        hall = new Hall();
        hall.setId(9L);
        hall.setHallType(1);
        hall.setRowCount(3);
        hall.setColCount(5);

        when(sessionService.getSellable(101L)).thenReturn(session);
        when(hallService.getRequired(9L)).thenReturn(hall);
        when(ticketMapper.listSoldSeatIds(101L)).thenReturn(List.of());
        when(bitmapRedis.loadRaw(101L)).thenReturn(new byte[0]);
        when(pricingService.previewByArea(any(), any(), anyList()))
                .thenReturn(Map.of(
                        "A", new BigDecimal("45.00"),
                        "B", new BigDecimal("48.00"),
                        "C", new BigDecimal("40.00")
                ));
    }

    @Test
    void keepsAislesOutOfConsecutiveRecommendations() {
        when(seatQueryService.listByHall(9L)).thenReturn(List.of(
                seat(1L, 1, 1, SeatType.NORMAL),
                seat(2L, 1, 2, SeatType.NORMAL),
                seat(3L, 1, 3, SeatType.NORMAL),
                seat(4L, 2, 1, SeatType.NORMAL),
                seat(5L, 2, 2, SeatType.BROKEN),
                seat(6L, 2, 4, SeatType.NORMAL),
                seat(7L, 2, 5, SeatType.NORMAL)
        ));

        SeatMapVO seatMap = seatMapService.seatMap(101L, 2);

        assertThat(seatMap.getRecommend()).isNotEmpty();
        for (int i = 0; i < seatMap.getRecommend().size(); i++) {
            int rowNo = seatMap.getRecommendRows().get(i);
            List<Integer> columns = seatMap.getRecommend().get(i);
            SeatRowVO row = seatMap.getRows().stream()
                    .filter(item -> item.getRowNo() == rowNo)
                    .findFirst()
                    .orElseThrow();
            assertThat(columns.get(1)).isEqualTo(columns.get(0) + 1);
            assertThat(row.getSeats())
                    .extracting(SeatItemVO::getColNo)
                    .containsAll(columns);
        }
        assertThat(seatMap.getRecommend())
                .contains(List.of(4, 5));
        assertThat(seatMap.getRecommendRows())
                .contains(2);
    }

    @Test
    void brokenSeatIsUnavailableAndEveryConfiguredRowIsReturned() {
        when(seatQueryService.listByHall(9L)).thenReturn(List.of(
                seat(1L, 1, 1, SeatType.NORMAL),
                seat(2L, 2, 2, SeatType.BROKEN)
        ));

        SeatMapVO seatMap = seatMapService.seatMap(101L, 2);

        assertThat(seatMap.getRows())
                .extracting(SeatRowVO::getRowNo)
                .containsExactly(1, 2, 3);
        assertThat(seatMap.getRows().get(1).getSeats())
                .singleElement()
                .extracting(SeatItemVO::getStatus)
                .isEqualTo(SeatStatus.UNAVAILABLE.getCode());
        assertThat(seatMap.getRows().get(2).getSeats()).isEmpty();
    }

    private Seat seat(Long id, int row, int col, SeatType type) {
        Seat seat = new Seat();
        seat.setId(id);
        seat.setHallId(9L);
        seat.setRowNo(row);
        seat.setColNo(col);
        seat.setSeatType(type.getCode());
        seat.setAreaCode("A");
        return seat;
    }
}
