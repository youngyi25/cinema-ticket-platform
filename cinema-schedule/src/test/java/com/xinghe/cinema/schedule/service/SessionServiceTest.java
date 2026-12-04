package com.xinghe.cinema.schedule.service;

import com.xinghe.cinema.cinema.entity.Cinema;
import com.xinghe.cinema.cinema.entity.Hall;
import com.xinghe.cinema.cinema.service.CinemaService;
import com.xinghe.cinema.cinema.service.HallService;
import com.xinghe.cinema.common.enums.SessionStatus;
import com.xinghe.cinema.common.exception.BizException;
import com.xinghe.cinema.common.lock.DistributedLock;
import com.xinghe.cinema.movie.entity.Movie;
import com.xinghe.cinema.movie.service.MovieService;
import com.xinghe.cinema.schedule.dto.UpdateSessionRequest;
import com.xinghe.cinema.schedule.entity.Session;
import com.xinghe.cinema.schedule.mapper.SessionMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SessionServiceTest {

    @Mock
    private SessionMapper sessionMapper;
    @Mock
    private CinemaService cinemaService;
    @Mock
    private HallService hallService;
    @Mock
    private MovieService movieService;
    @Mock
    private DistributedLock distributedLock;
    @Mock
    private PriceRuleService priceRuleService;

    private SessionService sessionService;

    @BeforeEach
    void setUp() {
        sessionService = new SessionService(
                sessionMapper, cinemaService, hallService, movieService, distributedLock, priceRuleService);
    }

    @Test
    void publishingInDisabledHallIsRejected() {
        Session session = session(5L, 9L, SessionStatus.STOPPED.getCode());
        when(sessionMapper.selectById(5L)).thenReturn(session);
        when(cinemaService.getRequired(7L)).thenReturn(cinema(1));
        when(hallService.getRequired(9L)).thenReturn(hall(0));

        assertThatThrownBy(() -> sessionService.updateStatus(5L, SessionStatus.ON_SALE.getCode()))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("影厅已停用");
        verify(sessionMapper, never()).updateById(any(Session.class));
    }

    @Test
    void republishingChecksConflictsButIgnoresItself() {
        Session session = session(5L, 9L, SessionStatus.STOPPED.getCode());
        Session conflict = session(6L, 9L, SessionStatus.ON_SALE.getCode());
        when(sessionMapper.selectById(5L)).thenReturn(session);
        when(cinemaService.getRequired(7L)).thenReturn(cinema(1));
        when(hallService.getRequired(9L)).thenReturn(hall(1));
        when(sessionMapper.findConflicts(9L, session.getStartTime(), session.getEndTime()))
                .thenReturn(List.of(session, conflict));

        assertThatThrownBy(() -> sessionService.updateStatus(5L, SessionStatus.ON_SALE.getCode()))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("场次时间冲突")
                .hasMessageContaining("id=6");
        verify(sessionMapper, never()).updateById(any(Session.class));
    }

    @Test
    void availableOnlyExcludesStoppedPastAndDisabledHallSessions() {
        LocalDateTime start = LocalDateTime.now().plusHours(2);
        Session available = session(1L, 11L, SessionStatus.ON_SALE.getCode(), start);
        Session disabledHall = session(2L, 12L, SessionStatus.ON_SALE.getCode(), start.plusHours(1));
        Session stopped = session(3L, 11L, SessionStatus.STOPPED.getCode(), start.plusHours(2));
        Session past = session(4L, 11L, SessionStatus.ON_SALE.getCode(), LocalDateTime.now().minusHours(1));
        when(sessionMapper.selectList(any())).thenReturn(List.of(available, disabledHall, stopped, past));
        when(cinemaService.getRequired(7L)).thenReturn(cinema(1));
        when(hallService.getRequired(11L)).thenReturn(hall(1));
        when(hallService.getRequired(12L)).thenReturn(hall(0));

        List<Session> result = sessionService.listByCinema(7L, LocalDate.now(), true);

        assertThat(result)
                .extracting(Session::getId)
                .containsExactly(1L);
    }

    @Test
    void updateWithOrderReferencesIsRejected() {
        Session existing = session(5L, 9L, SessionStatus.ON_SALE.getCode());
        when(sessionMapper.selectById(5L)).thenReturn(existing);
        when(distributedLock.tryLock(anyString(), anyLong(), anyLong())).thenReturn(true);
        when(sessionMapper.countOrderReferences(5L)).thenReturn(1L);

        UpdateSessionRequest request = updateRequest(9L, LocalDateTime.now().plusDays(2));

        assertThatThrownBy(() -> sessionService.update(5L, request))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("已有订单或票根");
        verify(sessionMapper, never()).updateById(any(Session.class));
        verify(sessionMapper, never()).findConflictsExcluding(anyLong(), anyLong(), any(), any());
    }

    @Test
    void updateUsesConflictQueryThatExcludesItself() {
        LocalDateTime start = LocalDateTime.now().plusDays(2).withNano(0);
        Session existing = session(5L, 9L, SessionStatus.ON_SALE.getCode(), start.minusDays(1));
        Session conflict = session(6L, 9L, SessionStatus.ON_SALE.getCode(), start);
        when(sessionMapper.selectById(5L)).thenReturn(existing);
        when(distributedLock.tryLock(anyString(), anyLong(), anyLong())).thenReturn(true);
        when(sessionMapper.countOrderReferences(5L)).thenReturn(0L);
        when(hallService.getRequired(9L)).thenReturn(hall(9L, 7L, 1));
        when(cinemaService.getRequired(7L)).thenReturn(cinema(1));
        when(movieService.getOnShelfRequired(3L)).thenReturn(movie(120));
        when(sessionMapper.findConflictsExcluding(
                eq(9L), eq(5L), eq(start), eq(start.plusMinutes(135))))
                .thenReturn(List.of(conflict));

        UpdateSessionRequest request = updateRequest(9L, start);

        assertThatThrownBy(() -> sessionService.update(5L, request))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("场次时间冲突")
                .hasMessageContaining("id=6");
        verify(sessionMapper, never()).findConflicts(anyLong(), any(), any());
        verify(sessionMapper, never()).updateById(any(Session.class));
    }

    @Test
    void updateCanSwitchHallWhenNewHallHasNoConflict() {
        LocalDateTime start = LocalDateTime.now().plusDays(3).withNano(0);
        Session existing = session(5L, 9L, SessionStatus.ON_SALE.getCode(), start.minusDays(1));
        existing.setPriceVersion(7L);
        when(sessionMapper.selectById(5L)).thenReturn(existing);
        when(distributedLock.tryLock(anyString(), anyLong(), anyLong())).thenReturn(true);
        when(sessionMapper.countOrderReferences(5L)).thenReturn(0L);
        when(hallService.getRequired(11L)).thenReturn(hall(11L, 7L, 1));
        when(cinemaService.getRequired(7L)).thenReturn(cinema(1));
        when(movieService.getOnShelfRequired(3L)).thenReturn(movie(120));
        when(sessionMapper.findConflictsExcluding(
                eq(11L), eq(5L), eq(start), eq(start.plusMinutes(135))))
                .thenReturn(List.of());

        UpdateSessionRequest request = updateRequest(11L, start);
        Session updated = sessionService.update(5L, request);

        assertThat(updated.getHallId()).isEqualTo(11L);
        assertThat(updated.getEndTime()).isEqualTo(start.plusMinutes(135));
        assertThat(updated.getPriceVersion()).isEqualTo(7L);
        verify(sessionMapper).updateById(existing);
        verify(distributedLock).tryLock("lock:schedule:hall:9", 3, 10);
        verify(distributedLock).tryLock("lock:schedule:hall:11", 3, 10);
    }

    @Test
    void canceledSessionCannotBeEdited() {
        Session canceled = session(5L, 9L, SessionStatus.CANCELED.getCode());
        when(sessionMapper.selectById(5L)).thenReturn(canceled);

        UpdateSessionRequest request = updateRequest(9L, LocalDateTime.now().plusDays(2));

        assertThatThrownBy(() -> sessionService.update(5L, request))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("已取消场次不能编辑");
        verify(distributedLock, never()).tryLock(anyString(), anyLong(), anyLong());
        verify(sessionMapper, never()).updateById(any(Session.class));
    }

    private Session session(Long id, Long hallId, int status) {
        return session(id, hallId, status, LocalDateTime.now().plusHours(id));
    }

    private Session session(Long id, Long hallId, int status, LocalDateTime start) {
        Session session = new Session();
        session.setId(id);
        session.setCinemaId(7L);
        session.setHallId(hallId);
        session.setStatus(status);
        session.setStartTime(start);
        session.setEndTime(start.plusHours(2));
        return session;
    }

    private Cinema cinema(int status) {
        Cinema cinema = new Cinema();
        cinema.setId(7L);
        cinema.setStatus(status);
        cinema.setCleanupMinutes(15);
        return cinema;
    }

    private Hall hall(int status) {
        Hall hall = new Hall();
        hall.setStatus(status);
        return hall;
    }

    private Hall hall(Long id, Long cinemaId, int status) {
        Hall hall = hall(status);
        hall.setId(id);
        hall.setCinemaId(cinemaId);
        return hall;
    }

    private Movie movie(int durationMinutes) {
        Movie movie = new Movie();
        movie.setId(3L);
        movie.setName("测试影片");
        movie.setDurationMinutes(durationMinutes);
        movie.setStatus(1);
        return movie;
    }

    private UpdateSessionRequest updateRequest(Long hallId, LocalDateTime startTime) {
        UpdateSessionRequest request = new UpdateSessionRequest();
        request.setCinemaId(7L);
        request.setHallId(hallId);
        request.setMovieId(3L);
        request.setStartTime(startTime);
        request.setBasePrice(new BigDecimal("49.90"));
        return request;
    }
}
