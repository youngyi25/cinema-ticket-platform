package com.xinghe.cinema.support;

import com.xinghe.cinema.cinema.dto.HallSeatLayoutItem;
import com.xinghe.cinema.common.enums.SeatType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class DemoSeatLayoutCatalogTest {

    @Test
    void everyHallUsesANonSquareTrapezoidLayoutWithInternalAisles() {
        for (DemoSeatLayoutCatalog.Profile profile : DemoSeatLayoutCatalog.all()) {
            assertThat(profile.rowCount()).isNotEqualTo(profile.colCount());

            Map<Integer, List<HallSeatLayoutItem>> rows = profile.layout().stream()
                    .collect(Collectors.groupingBy(HallSeatLayoutItem::getRowNo));
            int firstRowSeats = rows.get(1).size();
            int widestRowSeats = rows.values().stream().mapToInt(List::size).max().orElse(0);
            assertThat(firstRowSeats)
                    .as("%s front row should be narrower", profile.hallName())
                    .isLessThan(widestRowSeats);
            assertThat(rows.values().stream().anyMatch(row -> hasGap(row, profile.colCount())))
                    .as("%s should contain an internal aisle", profile.hallName())
                    .isTrue();
        }
    }

    @Test
    void layoutsHaveUniqueCoordinatesAndTypedSeats() {
        for (DemoSeatLayoutCatalog.Profile profile : DemoSeatLayoutCatalog.all()) {
            assertThat(profile.layout().stream()
                    .map(seat -> seat.getRowNo() + ":" + seat.getColNo())
                    .distinct()
                    .count()).isEqualTo(profile.layout().size());
        }

        assertThat(DemoSeatLayoutCatalog.standard().layout())
                .extracting(HallSeatLayoutItem::getSeatType)
                .contains(SeatType.COUPLE.getCode(), SeatType.ACCESSIBLE.getCode(), SeatType.BROKEN.getCode());
        assertThat(DemoSeatLayoutCatalog.couple().layout())
                .allSatisfy(seat -> assertThat(seat.getSeatType()).isIn(
                        SeatType.COUPLE.getCode(),
                        SeatType.ACCESSIBLE.getCode(),
                        SeatType.BROKEN.getCode()));
    }

    private boolean hasGap(List<HallSeatLayoutItem> row, int colCount) {
        if (row.isEmpty()) {
            return false;
        }
        int first = row.stream().mapToInt(HallSeatLayoutItem::getColNo).min().orElse(1);
        int last = row.stream().mapToInt(HallSeatLayoutItem::getColNo).max().orElse(colCount);
        return row.size() < last - first + 1;
    }
}
