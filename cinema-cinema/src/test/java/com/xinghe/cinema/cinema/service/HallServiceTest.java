package com.xinghe.cinema.cinema.service;

import com.xinghe.cinema.cinema.dto.HallCreateRequest;
import com.xinghe.cinema.cinema.dto.HallSeatLayoutItem;
import com.xinghe.cinema.cinema.dto.HallUpdateRequest;
import com.xinghe.cinema.cinema.entity.Cinema;
import com.xinghe.cinema.cinema.entity.Hall;
import com.xinghe.cinema.cinema.entity.Seat;
import com.xinghe.cinema.cinema.mapper.HallMapper;
import com.xinghe.cinema.cinema.mapper.SeatMapper;
import com.xinghe.cinema.common.exception.BizException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Collection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HallServiceTest {

    @Mock
    private HallMapper hallMapper;
    @Mock
    private SeatMapper seatMapper;
    @Mock
    private CinemaService cinemaService;

    private HallService hallService;

    @BeforeEach
    void setUp() {
        hallService = new HallService(hallMapper, seatMapper, cinemaService);
    }

    @Test
    void sparseLayoutCreatesOnlyConfiguredSeats() {
        stubCreateHall();
        HallCreateRequest request = request(5, 10);
        request.setLayout(List.of(
                layoutItem(1, 2, 1),
                layoutItem(1, 3, 2),
                layoutItem(4, 6, 3)
        ));

        Hall hall = hallService.createHall(request);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Seat>> seatsCaptor = ArgumentCaptor.forClass(List.class);
        verify(seatMapper).insertBatch(seatsCaptor.capture());
        List<Seat> seats = seatsCaptor.getValue();
        assertThat(seats).hasSize(3);
        assertThat(seats).extracting(Seat::getRowNo, Seat::getColNo, Seat::getSeatType)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(1, 2, 1),
                        org.assertj.core.groups.Tuple.tuple(1, 3, 2),
                        org.assertj.core.groups.Tuple.tuple(4, 6, 3)
                );
        assertThat(hall.getActualSeatCount()).isEqualTo(3);
        assertThat(hall.getId()).isEqualTo(21L);
    }

    @Test
    void createHallUsesDefaultScreenDimensionsWhenTheyAreOmitted() {
        stubCreateHall();
        HallCreateRequest request = request(2, 3);

        Hall hall = hallService.createHall(request);

        assertThat(hall.getScreenWidthMeters()).isEqualByComparingTo("16.00");
        assertThat(hall.getScreenHeightMeters()).isEqualByComparingTo("7.00");
        verify(seatMapper).insertBatch(anyList());
    }

    @Test
    void createHallRejectsInvalidScreenDimensionsBeforePersisting() {
        Cinema cinema = new Cinema();
        cinema.setId(7L);
        cinema.setStatus(1);
        when(cinemaService.getRequired(7L)).thenReturn(cinema);
        HallCreateRequest request = request(2, 3);
        request.setScreenWidthMeters(new BigDecimal("41.00"));

        assertThatThrownBy(() -> hallService.createHall(request))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("银幕宽度必须在 2 到 40 米之间");
        verify(hallMapper, never()).insert(any(Hall.class));
        verify(seatMapper, never()).insertBatch(anyList());
    }

    @Test
    void duplicateCoordinateIsRejected() {
        stubCreateHall();
        HallCreateRequest request = request(5, 10);
        request.setLayout(List.of(layoutItem(2, 2, 1), layoutItem(2, 2, 2)));

        assertThatThrownBy(() -> hallService.createHall(request))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("座位坐标重复");
        verify(seatMapper, never()).insertBatch(anyList());
    }

    @Test
    void outOfBoundsCoordinateIsRejected() {
        stubCreateHall();
        HallCreateRequest request = request(5, 10);
        request.setLayout(List.of(layoutItem(6, 1, 1)));

        assertThatThrownBy(() -> hallService.createHall(request))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("座位坐标越界");
        verify(seatMapper, never()).insertBatch(anyList());
    }

    @Test
    void explicitEmptyLayoutIsRejectedInsteadOfCreatingFullGrid() {
        stubCreateHall();
        HallCreateRequest request = request(5, 10);
        request.setLayout(List.of());

        assertThatThrownBy(() -> hallService.createHall(request))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("至少需要一个座位");
        verify(seatMapper, never()).insertBatch(anyList());
    }

    private void stubCreateHall() {
        Cinema cinema = new Cinema();
        cinema.setId(7L);
        cinema.setStatus(1);
        when(cinemaService.getRequired(7L)).thenReturn(cinema);
        doAnswer(invocation -> {
            Hall hall = invocation.getArgument(0);
            hall.setId(21L);
            return 1;
        }).when(hallMapper).insert(any(Hall.class));
    }

    @Test
    void updateWithoutReferencesReplacesTheRealLayout() {
        Hall existing = hall(21L, 1, 5, 10);
        when(hallMapper.selectById(21L)).thenReturn(existing);
        when(hallMapper.countLayoutReferences(21L)).thenReturn(0L);

        HallUpdateRequest request = updateRequest(1, 5, 10, List.of(
                layoutItem(1, 2, 1),
                layoutItem(3, 5, 2)
        ));
        Hall result = hallService.updateHall(21L, request);

        verify(seatMapper).deleteByHall(21L);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Seat>> seatsCaptor = ArgumentCaptor.forClass(List.class);
        verify(seatMapper).insertBatch(seatsCaptor.capture());
        assertThat(seatsCaptor.getValue())
                .extracting(Seat::getRowNo, Seat::getColNo, Seat::getSeatType)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(1, 2, 1),
                        org.assertj.core.groups.Tuple.tuple(3, 5, 2)
                );
        assertThat(result.getActualSeatCount()).isEqualTo(2);
        assertThat(result.getLayoutLocked()).isFalse();
    }

    @Test
    void updateWithReferencesRejectsLayoutChanges() {
        Hall existing = hall(21L, 1, 5, 10);
        when(hallMapper.selectById(21L)).thenReturn(existing);
        when(hallMapper.countLayoutReferences(21L)).thenReturn(1L);
        when(seatMapper.listByHall(21L)).thenReturn(List.of(
                seat(1, 2, 1, "C"),
                seat(3, 5, 2, "B")
        ));

        HallUpdateRequest request = updateRequest(1, 5, 10, List.of(
                layoutItem(1, 2, 1),
                layoutItem(3, 6, 2)
        ));

        assertThatThrownBy(() -> hallService.updateHall(21L, request))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("布局与厅型已锁定");
        verify(hallMapper, never()).updateById(any(Hall.class));
        verify(seatMapper, never()).deleteByHall(21L);
        verify(seatMapper, never()).insertBatch(anyList());
    }

    @Test
    void updateWithReferencesRejectsHallTypeAndGridChanges() {
        Hall existing = hall(21L, 1, 5, 10);
        when(hallMapper.selectById(21L)).thenReturn(existing);
        when(hallMapper.countLayoutReferences(21L)).thenReturn(1L);
        when(seatMapper.listByHall(21L)).thenReturn(List.of(
                seat(1, 2, 1, "C"),
                seat(3, 5, 2, "B")
        ));

        HallUpdateRequest request = updateRequest(2, 6, 10, List.of(
                layoutItem(1, 2, 1),
                layoutItem(3, 5, 2)
        ));

        assertThatThrownBy(() -> hallService.updateHall(21L, request))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("布局与厅型已锁定");
        verify(hallMapper, never()).updateById(any(Hall.class));
    }

    @Test
    void updateWithReferencesAllowsNameOnlyWhenLayoutIsUnchanged() {
        Hall existing = hall(21L, 1, 5, 10);
        when(hallMapper.selectById(21L)).thenReturn(existing);
        when(hallMapper.countLayoutReferences(21L)).thenReturn(1L);
        when(seatMapper.listByHall(21L)).thenReturn(List.of(
                seat(3, 5, 2, "B"),
                seat(1, 2, 1, "C")
        ));

        HallUpdateRequest request = updateRequest(1, 5, 10, List.of(
                layoutItem(1, 2, 1),
                layoutItem(3, 5, 2)
        ));
        request.setName("IMAX 厅（更名）");
        Hall result = hallService.updateHall(21L, request);

        verify(hallMapper).updateById(existing);
        verify(seatMapper, never()).deleteByHall(21L);
        verify(seatMapper, never()).insertBatch(anyList());
        assertThat(existing.getName()).isEqualTo("IMAX 厅（更名）");
        assertThat(result.getActualSeatCount()).isEqualTo(2);
        assertThat(result.getLayoutLocked()).isTrue();
    }

    @Test
    void updateWithReferencesAllowsScreenDimensionsWhenLayoutIsUnchanged() {
        Hall existing = hall(21L, 1, 5, 10);
        existing.setScreenWidthMeters(new BigDecimal("16.00"));
        existing.setScreenHeightMeters(new BigDecimal("7.00"));
        when(hallMapper.selectById(21L)).thenReturn(existing);
        when(hallMapper.countLayoutReferences(21L)).thenReturn(1L);
        when(seatMapper.listByHall(21L)).thenReturn(List.of(
                seat(1, 2, 1, "C"),
                seat(3, 5, 2, "B")
        ));

        HallUpdateRequest request = updateRequest(1, 5, 10, List.of(
                layoutItem(1, 2, 1),
                layoutItem(3, 5, 2)
        ));
        request.setName("IMAX 厅（银幕升级）");
        request.setScreenWidthMeters(new BigDecimal("22.50"));
        request.setScreenHeightMeters(new BigDecimal("9.25"));

        Hall result = hallService.updateHall(21L, request);

        assertThat(result.getName()).isEqualTo("IMAX 厅（银幕升级）");
        assertThat(result.getScreenWidthMeters()).isEqualByComparingTo("22.50");
        assertThat(result.getScreenHeightMeters()).isEqualByComparingTo("9.25");
        assertThat(result.getLayoutLocked()).isTrue();
        verify(hallMapper).updateById(existing);
        verify(seatMapper, never()).deleteByHall(21L);
        verify(seatMapper, never()).insertBatch(anyList());
    }

    @Test
    void updateRejectsEmptyLayoutBeforeChangingAnything() {
        Hall existing = hall(21L, 1, 5, 10);
        when(hallMapper.selectById(21L)).thenReturn(existing);

        HallUpdateRequest request = updateRequest(1, 5, 10, List.of());

        assertThatThrownBy(() -> hallService.updateHall(21L, request))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("至少需要一个座位");
        verify(hallMapper, never()).updateById(any(Hall.class));
        verify(seatMapper, never()).deleteByHall(21L);
        verify(seatMapper, never()).insertBatch(anyList());
    }

    @Test
    void curatedLayoutSyncDisablesHistoricalSeatsAndRemovesOnlyUnusedSeats() {
        Hall existing = hall(21L, 1, 3, 5);
        when(hallMapper.selectById(21L)).thenReturn(existing);
        when(hallMapper.countLayoutReferences(21L)).thenReturn(1L);
        when(seatMapper.listReferencedSeatIds(21L)).thenReturn(List.of(11L));
        when(seatMapper.listAllByHall(21L)).thenReturn(List.of(
                identifiedSeat(11L, 1, 1, 1, "C"),
                identifiedSeat(12L, 1, 2, 1, "C"),
                identifiedSeat(13L, 3, 5, 1, "C")
        ));

        Hall result = hallService.synchronizeSeatLayout(21L, List.of(
                layoutItem(1, 2, 2),
                layoutItem(2, 3, 1)
        ));

        @SuppressWarnings({"unchecked", "rawtypes"})
        ArgumentCaptor<Collection> deletedCaptor = ArgumentCaptor.forClass(Collection.class);
        verify(seatMapper).deleteBatchIds(deletedCaptor.capture());
        assertThat(deletedCaptor.getValue()).containsExactly(13L);

        verify(seatMapper).updateById(org.mockito.ArgumentMatchers.<Seat>argThat(
                seat -> seat.getId().equals(11L) && seat.getActive().equals(0)));
        verify(seatMapper).updateById(org.mockito.ArgumentMatchers.<Seat>argThat(
                seat -> seat.getId().equals(12L)
                        && seat.getActive().equals(1)
                        && seat.getSeatType().equals(2)));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Seat>> insertedCaptor = ArgumentCaptor.forClass(List.class);
        verify(seatMapper).insertBatch(insertedCaptor.capture());
        assertThat(insertedCaptor.getValue())
                .extracting(Seat::getRowNo, Seat::getColNo)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(2, 3));
        assertThat(result.getActualSeatCount()).isEqualTo(2);
    }

    private HallCreateRequest request(int rows, int cols) {
        HallCreateRequest request = new HallCreateRequest();
        request.setCinemaId(7L);
        request.setName("测试厅");
        request.setHallType(1);
        request.setRowCount(rows);
        request.setColCount(cols);
        return request;
    }

    private HallUpdateRequest updateRequest(int hallType, int rows, int cols, List<HallSeatLayoutItem> layout) {
        HallUpdateRequest request = new HallUpdateRequest();
        request.setName("测试厅");
        request.setHallType(hallType);
        request.setRowCount(rows);
        request.setColCount(cols);
        request.setLayout(layout);
        return request;
    }

    private Hall hall(Long id, int hallType, int rows, int cols) {
        Hall hall = new Hall();
        hall.setId(id);
        hall.setCinemaId(7L);
        hall.setName("测试厅");
        hall.setHallType(hallType);
        hall.setRowCount(rows);
        hall.setColCount(cols);
        hall.setStatus(1);
        return hall;
    }

    private Seat seat(int row, int col, int type, String area) {
        Seat seat = new Seat();
        seat.setHallId(21L);
        seat.setRowNo(row);
        seat.setColNo(col);
        seat.setSeatType(type);
        seat.setAreaCode(area);
        seat.setActive(1);
        return seat;
    }

    private Seat identifiedSeat(Long id, int row, int col, int type, String area) {
        Seat seat = seat(row, col, type, area);
        seat.setId(id);
        return seat;
    }

    private HallSeatLayoutItem layoutItem(int row, int col, int type) {
        HallSeatLayoutItem item = new HallSeatLayoutItem();
        item.setRowNo(row);
        item.setColNo(col);
        item.setSeatType(type);
        return item;
    }
}
