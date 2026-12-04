package com.xinghe.cinema.cinema.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.xinghe.cinema.cinema.entity.Hall;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface HallMapper extends BaseMapper<Hall> {

    /** 排片插入时锁住影厅行，作为「同一影厅不能并发排片」的 DB 级备选方案（文档 5.3）。 */
    @Select("SELECT id FROM hall WHERE id = #{hallId} FOR UPDATE")
    Long lockById(Long hallId);

    /**
     * 影厅是否已经被场次、订单或票根引用。
     * 该计数用于冻结会改变 seat_id 与 bitmap 坐标语义的布局字段。
     */
    @Select("SELECT " +
            "(SELECT COUNT(*) FROM `session` WHERE hall_id = #{hallId}) + " +
            "(SELECT COUNT(*) FROM order_item oi JOIN seat s ON s.id = oi.seat_id WHERE s.hall_id = #{hallId}) + " +
            "(SELECT COUNT(*) FROM ticket t JOIN seat s ON s.id = t.seat_id WHERE s.hall_id = #{hallId})")
    long countLayoutReferences(Long hallId);
}
