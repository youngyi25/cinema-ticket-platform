package com.xinghe.cinema.cinema.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.xinghe.cinema.cinema.entity.Seat;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface SeatMapper extends BaseMapper<Seat> {

    @Select("SELECT * FROM seat WHERE hall_id = #{hallId} AND active = 1 ORDER BY row_no, col_no")
    List<Seat> listByHall(Long hallId);

    @Select("SELECT * FROM seat WHERE hall_id = #{hallId} ORDER BY row_no, col_no")
    List<Seat> listAllByHall(Long hallId);

    @Select("SELECT COUNT(*) FROM seat WHERE hall_id = #{hallId} AND active = 1")
    int countByHall(Long hallId);

    /**
     * Seats referenced by an order item or ticket must keep their IDs and
     * coordinates so historical business records remain traceable.
     */
    @Select("SELECT DISTINCT s.id FROM seat s WHERE s.hall_id = #{hallId} AND (" +
            "EXISTS (SELECT 1 FROM order_item oi WHERE oi.seat_id = s.id) OR " +
            "EXISTS (SELECT 1 FROM ticket t WHERE t.seat_id = s.id))")
    List<Long> listReferencedSeatIds(Long hallId);

    @Delete("DELETE FROM seat WHERE hall_id = #{hallId}")
    int deleteByHall(Long hallId);

    @Insert("<script>" +
            "INSERT INTO seat (hall_id, row_no, col_no, seat_type, area_code, active) VALUES " +
            "<foreach collection='seats' item='s' separator=','>" +
            "(#{s.hallId}, #{s.rowNo}, #{s.colNo}, #{s.seatType}, #{s.areaCode}, #{s.active})" +
            "</foreach>" +
            "</script>")
    int insertBatch(@Param("seats") List<Seat> seats);
}
