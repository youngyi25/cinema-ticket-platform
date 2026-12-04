package com.xinghe.cinema.cinema.service;

import com.xinghe.cinema.cinema.dto.HallCreateRequest;
import com.xinghe.cinema.cinema.dto.HallSeatLayoutItem;
import com.xinghe.cinema.cinema.dto.HallUpdateRequest;
import com.xinghe.cinema.cinema.entity.Cinema;
import com.xinghe.cinema.cinema.entity.Hall;
import com.xinghe.cinema.cinema.entity.Seat;
import com.xinghe.cinema.cinema.mapper.HallMapper;
import com.xinghe.cinema.cinema.mapper.SeatMapper;
import com.xinghe.cinema.common.enums.HallType;
import com.xinghe.cinema.common.enums.SeatType;
import com.xinghe.cinema.common.exception.BizException;
import com.xinghe.cinema.common.util.SeatBitmapUtil;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 影厅与座位。建厅时一次性生成座位行（座位是静态基础数据，与「场次座位」不同，后者不预生成）。
 */
@Service
public class HallService {

    private static final BigDecimal DEFAULT_SCREEN_WIDTH_METERS = new BigDecimal("16.00");
    private static final BigDecimal DEFAULT_SCREEN_HEIGHT_METERS = new BigDecimal("7.00");

    private final HallMapper hallMapper;
    private final SeatMapper seatMapper;
    private final CinemaService cinemaService;

    public HallService(HallMapper hallMapper, SeatMapper seatMapper, CinemaService cinemaService) {
        this.hallMapper = hallMapper;
        this.seatMapper = seatMapper;
        this.cinemaService = cinemaService;
    }

    public Hall getRequired(Long hallId) {
        Hall h = hallMapper.selectById(hallId);
        if (h == null) {
            throw new BizException("影厅不存在: " + hallId);
        }
        return h;
    }

    public Hall getForEdit(Long hallId) {
        Hall hall = getRequired(hallId);
        hall.setActualSeatCount(seatMapper.countByHall(hallId));
        hall.setLayoutLocked(hallMapper.countLayoutReferences(hallId) > 0);
        return hall;
    }

    public long countAll() {
        return hallMapper.selectCount(null);
    }

    @Transactional(rollbackFor = Exception.class)
    public Hall createHall(HallCreateRequest req) {
        Cinema cinema = cinemaService.getRequired(req.getCinemaId());
        if (cinema.getStatus() == null || cinema.getStatus() != 1) {
            throw new BizException("影院已停业，不能建厅");
        }
        validateGrid(req.getRowCount(), req.getColCount());

        Hall hall = new Hall();
        hall.setCinemaId(req.getCinemaId());
        hall.setName(req.getName().trim());
        hall.setHallType(normalizeHallType(req.getHallType()));
        hall.setRowCount(req.getRowCount());
        hall.setColCount(req.getColCount());
        hall.setScreenWidthMeters(resolveScreenValue(
                req.getScreenWidthMeters(), DEFAULT_SCREEN_WIDTH_METERS, "银幕宽度", 2, 40));
        hall.setScreenHeightMeters(resolveScreenValue(
                req.getScreenHeightMeters(), DEFAULT_SCREEN_HEIGHT_METERS, "银幕高度", 1, 20));
        hall.setStatus(1);
        hallMapper.insert(hall);

        List<Seat> seats = buildSeats(hall, req.getLayout());
        seatMapper.insertBatch(seats);
        hall.setActualSeatCount(seats.size());
        hall.setLayoutLocked(false);
        return hall;
    }

    /**
     * 编辑影厅。已有场次、订单或票根时，布局与厅型冻结，但仍允许修改名称和银幕尺寸。
     */
    @Transactional(rollbackFor = Exception.class)
    public Hall updateHall(Long hallId, HallUpdateRequest req) {
        hallMapper.lockById(hallId);
        Hall hall = getRequired(hallId);
        validateGrid(req.getRowCount(), req.getColCount());

        Hall candidate = new Hall();
        candidate.setId(hallId);
        candidate.setCinemaId(hall.getCinemaId());
        candidate.setHallType(normalizeHallType(req.getHallType()));
        candidate.setRowCount(req.getRowCount());
        candidate.setColCount(req.getColCount());
        List<Seat> requestedSeats = buildSeats(candidate, req.getLayout());

        boolean referenced = hallMapper.countLayoutReferences(hallId) > 0;
        if (referenced) {
            List<Seat> currentSeats = seatMapper.listByHall(hallId);
            boolean layoutChanged = !Objects.equals(hall.getHallType(), candidate.getHallType())
                    || !Objects.equals(hall.getRowCount(), candidate.getRowCount())
                    || !Objects.equals(hall.getColCount(), candidate.getColCount())
                    || !sameLayout(currentSeats, requestedSeats);
            if (layoutChanged) {
                throw new BizException("影厅已有场次或票务记录，布局与厅型已锁定，只能修改影厅名称和银幕尺寸");
            }
            hall.setName(req.getName().trim());
            hall.setScreenWidthMeters(resolveScreenValue(
                    req.getScreenWidthMeters(), hall.getScreenWidthMeters(), "银幕宽度", 2, 40));
            hall.setScreenHeightMeters(resolveScreenValue(
                    req.getScreenHeightMeters(), hall.getScreenHeightMeters(), "银幕高度", 1, 20));
            hallMapper.updateById(hall);
            hall.setActualSeatCount(currentSeats.size());
            hall.setLayoutLocked(true);
            return hall;
        }

        hall.setName(req.getName().trim());
        hall.setHallType(candidate.getHallType());
        hall.setRowCount(candidate.getRowCount());
        hall.setColCount(candidate.getColCount());
        hall.setScreenWidthMeters(resolveScreenValue(
                req.getScreenWidthMeters(), hall.getScreenWidthMeters(), "银幕宽度", 2, 40));
        hall.setScreenHeightMeters(resolveScreenValue(
                req.getScreenHeightMeters(), hall.getScreenHeightMeters(), "银幕高度", 1, 20));
        hallMapper.updateById(hall);
        seatMapper.deleteByHall(hallId);
        seatMapper.insertBatch(requestedSeats);
        hall.setActualSeatCount(requestedSeats.size());
        hall.setLayoutLocked(false);
        return hall;
    }

    /**
     * Synchronizes a curated seat layout without invalidating historical order
     * items or tickets. Referenced seats outside the current layout keep their
     * IDs and coordinates but are disabled, so they remain traceable without
     * appearing in the hall's current sellable inventory.
     */
    @Transactional(rollbackFor = Exception.class)
    public Hall synchronizeSeatLayout(Long hallId, List<HallSeatLayoutItem> layout) {
        hallMapper.lockById(hallId);
        Hall hall = getRequired(hallId);
        List<Seat> requestedSeats = buildSeats(hall, layout);
        List<Seat> currentSeats = seatMapper.listAllByHall(hallId);
        Set<Long> referencedIds = new HashSet<>(seatMapper.listReferencedSeatIds(hallId));

        Map<String, Seat> currentByCoordinate = currentSeats.stream()
                .collect(Collectors.toMap(this::coordinateKey, Function.identity()));
        Map<String, Seat> requestedByCoordinate = requestedSeats.stream()
                .collect(Collectors.toMap(this::coordinateKey, Function.identity()));

        List<Long> removableSeatIds = new ArrayList<>();
        for (Seat current : currentSeats) {
            String coordinate = coordinateKey(current);
            Seat requested = requestedByCoordinate.get(coordinate);
            if (requested == null && referencedIds.contains(current.getId())) {
                if (!isActive(current)) {
                    continue;
                }
                current.setActive(0);
                seatMapper.updateById(current);
                continue;
            }
            if (requested == null) {
                removableSeatIds.add(current.getId());
            }
        }
        if (!removableSeatIds.isEmpty()) {
            seatMapper.deleteBatchIds(removableSeatIds);
        }

        List<Seat> missingSeats = new ArrayList<>();
        for (Seat requested : requestedSeats) {
            Seat current = currentByCoordinate.get(coordinateKey(requested));
            if (current == null) {
                missingSeats.add(requested);
                continue;
            }
            boolean changed = !Objects.equals(current.getActive(), 1)
                    || !Objects.equals(current.getSeatType(), requested.getSeatType())
                    || !Objects.equals(
                            normalizeArea(current.getAreaCode()),
                            normalizeArea(requested.getAreaCode()));
            if (changed) {
                current.setActive(1);
                current.setSeatType(requested.getSeatType());
                current.setAreaCode(requested.getAreaCode());
                seatMapper.updateById(current);
            }
        }
        if (!missingSeats.isEmpty()) {
            seatMapper.insertBatch(missingSeats);
        }

        hall.setActualSeatCount(requestedSeats.size());
        hall.setLayoutLocked(hallMapper.countLayoutReferences(hallId) > 0);
        return hall;
    }

    /**
     * 座位生成规则（文档 7.3 座位分区）：
     * 两侧 edge 列 → C 区（便宜）；中间区域中，前排 30% 与后排 25% → A 区，其余 → B 区（最贵）。
     * 情侣厅所有座位标记 seat_type=2。
     */
    private List<Seat> buildSeats(Hall hall, List<HallSeatLayoutItem> layout) {
        int rows = hall.getRowCount();
        int cols = hall.getColCount();
        if (layout == null) {
            return buildFullGrid(hall, rows, cols);
        }

        int edge = Math.max(1, cols / 5);
        int aEnd = (int) Math.ceil(rows * 0.3);
        int bEnd = (int) Math.ceil(rows * 0.75);
        boolean coupleHall = HallType.COUPLE.getCode() == hall.getHallType();
        Set<Long> coordinates = new HashSet<>();
        List<Seat> seats = new ArrayList<>(layout.size());
        for (HallSeatLayoutItem item : layout) {
            if (item == null || item.getRowNo() == null || item.getColNo() == null) {
                throw new BizException("座位布局中存在空坐标");
            }
            int row = item.getRowNo();
            int col = item.getColNo();
            if (row < 1 || row > rows || col < 1 || col > cols) {
                throw new BizException("座位坐标越界: " + row + "排" + col + "座");
            }
            long coordinate = (long) row * (cols + 1L) + col;
            if (!coordinates.add(coordinate)) {
                throw new BizException("座位坐标重复: " + row + "排" + col + "座");
            }
            int seatType = item.getSeatType() == null
                    ? (coupleHall ? SeatType.COUPLE.getCode() : SeatType.NORMAL.getCode())
                    : item.getSeatType();
            if (seatType < SeatType.NORMAL.getCode() || seatType > SeatType.BROKEN.getCode()) {
                throw new BizException("座位类型不正确: " + row + "排" + col + "座");
            }
            String area = normalizeArea(item.getAreaCode());
            if (area == null) {
                area = resolveArea(row, col, rows, cols, edge, aEnd, bEnd);
            }
            seats.add(newSeat(hall.getId(), row, col, seatType, area));
        }
        if (seats.isEmpty()) {
            throw new BizException("影厅至少需要一个座位");
        }
        return seats;
    }

    private List<Seat> buildFullGrid(Hall hall, int rows, int cols) {
        int edge = Math.max(1, cols / 5);
        int aEnd = (int) Math.ceil(rows * 0.3);
        int bEnd = (int) Math.ceil(rows * 0.75);
        boolean coupleHall = HallType.COUPLE.getCode() == hall.getHallType();

        List<Seat> seats = new ArrayList<>(rows * cols);
        for (int r = 1; r <= rows; r++) {
            for (int c = 1; c <= cols; c++) {
                seats.add(newSeat(hall.getId(), r, c,
                        coupleHall ? SeatType.COUPLE.getCode() : SeatType.NORMAL.getCode(),
                        resolveArea(r, c, rows, cols, edge, aEnd, bEnd)));
            }
        }
        return seats;
    }

    private void validateGrid(Integer rows, Integer cols) {
        if (rows == null || rows < 1 || rows > 40) {
            throw new BizException("影厅行数必须在 1 到 40 之间");
        }
        if (cols == null || cols < 1 || cols > SeatBitmapUtil.MAX_COL_PER_WORD) {
            throw new BizException("影厅列数必须在 1 到 " + SeatBitmapUtil.MAX_COL_PER_WORD + " 之间");
        }
    }

    private BigDecimal resolveScreenValue(BigDecimal requested, BigDecimal fallback,
                                          String label, int min, int max) {
        BigDecimal value = requested == null ? fallback : requested;
        if (value == null) {
            value = "银幕宽度".equals(label) ? DEFAULT_SCREEN_WIDTH_METERS : DEFAULT_SCREEN_HEIGHT_METERS;
        }
        if (value.compareTo(BigDecimal.valueOf(min)) < 0 || value.compareTo(BigDecimal.valueOf(max)) > 0) {
            throw new BizException(label + "必须在 " + min + " 到 " + max + " 米之间");
        }
        return value.setScale(2, java.math.RoundingMode.HALF_UP);
    }

    private int normalizeHallType(Integer hallType) {
        int type = hallType == null ? HallType.NORMAL.getCode() : hallType;
        if (type < HallType.NORMAL.getCode() || type > HallType.DOLBY.getCode()) {
            throw new BizException("影厅类型不正确");
        }
        return type;
    }

    private boolean sameLayout(List<Seat> currentSeats, List<Seat> requestedSeats) {
        if (currentSeats.size() != requestedSeats.size()) {
            return false;
        }
        Map<String, Seat> currentByCoordinate = currentSeats.stream()
                .collect(Collectors.toMap(this::coordinateKey, Function.identity()));
        for (Seat requested : requestedSeats) {
            Seat current = currentByCoordinate.get(coordinateKey(requested));
            if (current == null
                    || !Objects.equals(current.getSeatType(), requested.getSeatType())
                    || !Objects.equals(normalizeArea(current.getAreaCode()), normalizeArea(requested.getAreaCode()))) {
                return false;
            }
        }
        return true;
    }

    private String coordinateKey(Seat seat) {
        return seat.getRowNo() + ":" + seat.getColNo();
    }

    private Seat newSeat(Long hallId, int row, int col, int seatType, String areaCode) {
        Seat seat = new Seat();
        seat.setHallId(hallId);
        seat.setRowNo(row);
        seat.setColNo(col);
        seat.setSeatType(seatType);
        seat.setAreaCode(areaCode);
        seat.setActive(1);
        return seat;
    }

    private boolean isActive(Seat seat) {
        return Objects.equals(seat.getActive(), 1);
    }

    private String normalizeArea(String areaCode) {
        if (areaCode == null || areaCode.isBlank()) {
            return null;
        }
        String area = areaCode.trim().toUpperCase();
        if (!List.of("A", "B", "C").contains(area)) {
            throw new BizException("价格分区只能是 A、B 或 C");
        }
        return area;
    }

    private String resolveArea(int row, int col, int rows, int cols, int edge, int aEnd, int bEnd) {
        if (col <= edge || col > cols - edge) {
            return "C";
        }
        if (row <= aEnd) {
            return "A";
        }
        if (row <= bEnd) {
            return "B";
        }
        return "A";
    }

    public List<Seat> listSeats(Long hallId) {
        return seatMapper.listByHall(hallId);
    }

    public void updateStatus(Long hallId, Integer status) {
        if (status == null || (status != 0 && status != 1)) {
            throw new BizException("影厅状态只能是启用或停用");
        }
        Hall hall = getRequired(hallId);
        hall.setStatus(status);
        hallMapper.updateById(hall);
    }
}
