package com.xinghe.cinema.cinema.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * 影厅真实座位坐标。未出现在 layout 中的网格位置表示过道或空位。
 */
@Data
public class HallSeatLayoutItem {

    @NotNull(message = "座位排号不能为空")
    @Min(value = 1, message = "座位排号至少为 1")
    @Max(value = 40, message = "座位排号最多为 40")
    private Integer rowNo;

    @NotNull(message = "座位列号不能为空")
    @Min(value = 1, message = "座位列号至少为 1")
    @Max(value = 64, message = "座位列号最多为 64")
    private Integer colNo;

    /** 1 普通 / 2 情侣 / 3 无障碍 / 4 损坏；为空时按厅型使用默认值。 */
    @Min(value = 1, message = "座位类型不正确")
    @Max(value = 4, message = "座位类型不正确")
    private Integer seatType;

    /** A/B/C 价格分区；为空时由服务端根据坐标计算。 */
    @Pattern(regexp = "[ABCabc]", message = "价格分区只能是 A、B 或 C")
    private String areaCode;
}
