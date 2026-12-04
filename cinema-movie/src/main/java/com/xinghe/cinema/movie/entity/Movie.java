package com.xinghe.cinema.movie.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 影片。文档未给出 DDL，按 movie-service 职责补：片长是排片计算 end_time 的必要字段。
 */
@Data
@TableName("movie")
public class Movie {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String name;

    /** 片长（分钟），排片时 end_time = start_time + duration + cleanup_minutes。 */
    private Integer durationMinutes;

    /** 影片类型，如「科幻 / 冒险」。 */
    private String genre;

    /** 影片语言。 */
    private String language;

    /** 制片国家或地区。 */
    private String country;

    /** 展示评分，范围 0-10。 */
    private BigDecimal rating;

    /** 剧情简介。 */
    private String synopsis;

    private String director;

    private String actors;

    private String posterUrl;

    private LocalDate releaseDate;

    /** 1 上架 / 0 下架。 */
    private Integer status;

    private LocalDateTime createdAt;
}
