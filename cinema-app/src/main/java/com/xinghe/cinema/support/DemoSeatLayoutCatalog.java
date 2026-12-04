package com.xinghe.cinema.support;

import com.xinghe.cinema.cinema.dto.HallSeatLayoutItem;
import com.xinghe.cinema.common.enums.SeatType;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BiFunction;

/**
 * Realistic layouts for the local demonstration cinema.
 *
 * <p>The seat bitmap still uses a rectangular coordinate system, while missing
 * coordinates inside the seat band become aisles. Front rows are deliberately
 * narrower and the three halls use different aisle and seat-type patterns.</p>
 */
public final class DemoSeatLayoutCatalog {

    public static final String STANDARD_HALL_NAME = "1号厅";
    public static final String IMAX_HALL_NAME = "IMAX厅";
    public static final String COUPLE_HALL_NAME = "情侣厅";

    private static final Profile STANDARD = profile(
            STANDARD_HALL_NAME, 1, 10, 20,
            new int[]{7, 6, 4, 3, 3, 2, 2, 2, 2, 2},
            new int[]{14, 15, 17, 18, 18, 19, 19, 19, 19, 19},
            Set.of(5, 16),
            DemoSeatLayoutCatalog::standardSeatType);

    private static final Profile IMAX = profile(
            IMAX_HALL_NAME, 3, 15, 24,
            new int[]{8, 7, 6, 5, 4, 4, 3, 3, 3, 2, 2, 2, 2, 2, 2},
            new int[]{17, 18, 19, 20, 21, 21, 22, 22, 22, 23, 23, 23, 23, 23, 23},
            Set.of(7, 18),
            DemoSeatLayoutCatalog::imaxSeatType);

    private static final Profile COUPLE = profile(
            COUPLE_HALL_NAME, 2, 8, 12,
            new int[]{4, 4, 3, 3, 2, 2, 2, 2},
            new int[]{9, 9, 10, 10, 11, 11, 11, 11},
            Set.of(6, 7),
            DemoSeatLayoutCatalog::coupleSeatType);

    private static final List<Profile> ALL = List.of(STANDARD, IMAX, COUPLE);

    private DemoSeatLayoutCatalog() {
    }

    public static Profile standard() {
        return STANDARD;
    }

    public static Profile imax() {
        return IMAX;
    }

    public static Profile couple() {
        return COUPLE;
    }

    public static List<Profile> all() {
        return ALL;
    }

    private static Profile profile(String hallName, int hallType, int rowCount, int colCount,
                                   int[] rowStarts, int[] rowEnds, Set<Integer> aisleColumns,
                                   BiFunction<Integer, Integer, Integer> seatTypeResolver) {
        List<HallSeatLayoutItem> seats = new ArrayList<>();
        for (int row = 1; row <= rowCount; row++) {
            for (int col = rowStarts[row - 1]; col <= rowEnds[row - 1]; col++) {
                if (aisleColumns.contains(col)) {
                    continue;
                }
                HallSeatLayoutItem seat = new HallSeatLayoutItem();
                seat.setRowNo(row);
                seat.setColNo(col);
                seat.setSeatType(seatTypeResolver.apply(row, col));
                seats.add(seat);
            }
        }
        return new Profile(hallName, hallType, rowCount, colCount, List.copyOf(seats));
    }

    private static int standardSeatType(int row, int col) {
        if (row == 10 && (col == 3 || col == 18)) {
            return SeatType.ACCESSIBLE.getCode();
        }
        if (row == 7 && col == 7) {
            return SeatType.BROKEN.getCode();
        }
        if (row >= 8 && col >= 8 && col <= 13) {
            return SeatType.COUPLE.getCode();
        }
        return SeatType.NORMAL.getCode();
    }

    private static int imaxSeatType(int row, int col) {
        if (row == 15 && (col == 2 || col == 23)) {
            return SeatType.ACCESSIBLE.getCode();
        }
        if (row == 11 && col == 11) {
            return SeatType.BROKEN.getCode();
        }
        return SeatType.NORMAL.getCode();
    }

    private static int coupleSeatType(int row, int col) {
        if (row == 8 && (col == 2 || col == 11)) {
            return SeatType.ACCESSIBLE.getCode();
        }
        if (row == 7 && col == 4) {
            return SeatType.BROKEN.getCode();
        }
        return SeatType.COUPLE.getCode();
    }

    public record Profile(String hallName, int hallType, int rowCount, int colCount,
                          List<HallSeatLayoutItem> layout) {
    }
}
