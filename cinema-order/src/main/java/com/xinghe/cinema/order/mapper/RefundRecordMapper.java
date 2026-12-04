package com.xinghe.cinema.order.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.xinghe.cinema.order.entity.RefundRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;
import java.util.List;

@Mapper
public interface RefundRecordMapper extends BaseMapper<RefundRecord> {

    @Select("SELECT * FROM refund_record WHERE order_no = #{orderNo} ORDER BY id DESC")
    List<RefundRecord> listByOrderNo(String orderNo);

    @Select("SELECT * FROM refund_record WHERE biz_key = #{bizKey} LIMIT 1")
    RefundRecord findByBizKey(String bizKey);

    @Select("SELECT * FROM refund_record ORDER BY id DESC LIMIT #{limit}")
    List<RefundRecord> listRecent(int limit);

    @Update("UPDATE refund_record SET status = #{status} WHERE id = #{id}")
    int updateStatus(RefundRecord record);

    @Select("SELECT COUNT(*) FROM refund_record WHERE status = 0")
    long countPending();

    @Select("SELECT COALESCE(SUM(refund_amount), 0) FROM refund_record WHERE status = 1")
    BigDecimal sumCompletedRefundAmount();

    @Select("<script>SELECT * FROM refund_record WHERE 1 = 1 " +
            "<if test='status != null'>AND status = #{status} </if>" +
            "<if test='keyword != null and keyword != \"\"'>" +
            "AND (order_no LIKE CONCAT('%', #{keyword}, '%') " +
            "OR reason LIKE CONCAT('%', #{keyword}, '%')) </if>" +
            "ORDER BY id DESC LIMIT #{limit} OFFSET #{offset}</script>")
    List<RefundRecord> adminPage(@Param("status") Integer status,
                                 @Param("keyword") String keyword,
                                 @Param("limit") int limit,
                                 @Param("offset") int offset);

    @Select("<script>SELECT COUNT(*) FROM refund_record WHERE 1 = 1 " +
            "<if test='status != null'>AND status = #{status} </if>" +
            "<if test='keyword != null and keyword != \"\"'>" +
            "AND (order_no LIKE CONCAT('%', #{keyword}, '%') " +
            "OR reason LIKE CONCAT('%', #{keyword}, '%')) </if></script>")
    long adminCount(@Param("status") Integer status, @Param("keyword") String keyword);
}
