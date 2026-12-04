package com.xinghe.cinema.cinema.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 影厅（文档 1.4）。row_count/col_count 决定 bitmap 排布。
 */
@Data
@TableName("hall")
public class Hall {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long cinemaId;

    private String name;

    /** 1 普通 / 2 情侣 / 3 IMAX / 4 杜比。 */
    private Integer hallType;

    private Integer rowCount;

    private Integer colCount;

    /** 银幕物理宽度，单位米。 */
    private BigDecimal screenWidthMeters;

    /** 银幕物理高度，单位米。 */
    private BigDecimal screenHeightMeters;

    private Integer status;

    /** 数据库中的实际座位数，不参与持久化。 */
    @TableField(exist = false)
    private Integer actualSeatCount;

    /** 是否已有场次或票务引用；此类影厅只能修改名称，布局与厅型冻结。 */
    @TableField(exist = false)
    private Boolean layoutLocked;

    /** 位图坐标容量（行 × 列），过道位置也会占一个 bit。 */
    public int seatCount() {
        return (rowCount == null ? 0 : rowCount) * (colCount == null ? 0 : colCount);
    }
}
