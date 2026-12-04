package com.xinghe.cinema.order.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.xinghe.cinema.order.entity.SeatReleaseTask;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface SeatReleaseTaskMapper extends BaseMapper<SeatReleaseTask> {

    @Select("SELECT * FROM seat_release_task WHERE source_type = #{sourceType} AND source_id = #{sourceId}")
    SeatReleaseTask findBySource(@Param("sourceType") String sourceType, @Param("sourceId") Long sourceId);

    @Select("SELECT * FROM seat_release_task WHERE status = 0 AND next_retry_at <= NOW() " +
            "ORDER BY next_retry_at LIMIT #{limit}")
    List<SeatReleaseTask> findDue(int limit);

    @Update("UPDATE seat_release_task SET status = 1, last_error = NULL, updated_at = NOW() WHERE id = #{id}")
    int markSuccess(Long id);

    @Update("UPDATE seat_release_task SET status = #{status}, retries = #{retries}, " +
            "next_retry_at = #{nextRetryAt}, last_error = #{lastError}, updated_at = NOW() WHERE id = #{id}")
    int markFailure(@Param("id") Long id, @Param("status") int status, @Param("retries") int retries,
                    @Param("nextRetryAt") LocalDateTime nextRetryAt, @Param("lastError") String lastError);

    @Update("UPDATE seat_release_task SET status = 0, retries = 0, next_retry_at = NOW(), " +
            "last_error = #{lastError}, updated_at = NOW() WHERE id = #{id}")
    int reset(@Param("id") Long id, @Param("lastError") String lastError);

    @Select("SELECT COUNT(*) FROM seat_release_task WHERE status = 0")
    long countPending();

    @Select("SELECT * FROM seat_release_task WHERE status = 0 ORDER BY id DESC LIMIT #{limit}")
    List<SeatReleaseTask> listPending(int limit);
}
