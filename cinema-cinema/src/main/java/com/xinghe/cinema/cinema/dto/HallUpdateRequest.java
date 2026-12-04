package com.xinghe.cinema.cinema.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 影厅编辑请求。所属影院创建后不可变更，避免历史场次归属漂移。
 */
@Data
public class HallUpdateRequest {

    @NotBlank(message = "影厅名称不能为空")
    @Size(max = 32, message = "影厅名称不能超过 32 个字符")
    private String name;

    @NotNull(message = "影厅类型不能为空")
    @Min(value = 1, message = "影厅类型不正确")
    @Max(value = 4, message = "影厅类型不正确")
    private Integer hallType;

    @NotNull(message = "行数不能为空")
    @Min(value = 1, message = "行数至少 1")
    @Max(value = 40, message = "行数最多 40")
    private Integer rowCount;

    @NotNull(message = "列数不能为空")
    @Min(value = 1, message = "列数至少 1")
    @Max(value = 64, message = "列数最多 64（单 word 上限）")
    private Integer colCount;

    @DecimalMin(value = "2.00", message = "银幕宽度至少 2 米")
    @DecimalMax(value = "40.00", message = "银幕宽度最多 40 米")
    @Digits(integer = 2, fraction = 2, message = "银幕宽度最多保留两位小数")
    private BigDecimal screenWidthMeters;

    @DecimalMin(value = "1.00", message = "银幕高度至少 1 米")
    @DecimalMax(value = "20.00", message = "银幕高度最多 20 米")
    @Digits(integer = 2, fraction = 2, message = "银幕高度最多保留两位小数")
    private BigDecimal screenHeightMeters;

    @Valid
    @NotEmpty(message = "影厅至少需要一个座位")
    @Size(max = 2560, message = "座位布局不能超过 40 × 64 个座位")
    private List<HallSeatLayoutItem> layout;
}
