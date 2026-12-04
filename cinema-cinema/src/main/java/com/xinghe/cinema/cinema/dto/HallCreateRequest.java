package com.xinghe.cinema.cinema.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 建厅请求。rowCount/colCount 上限 64：单排一座一 long 的技术边界（文档 3.4）。
 */
@Data
public class HallCreateRequest {

    @NotNull(message = "影院不能为空")
    private Long cinemaId;

    @NotBlank(message = "影厅名称不能为空")
    private String name;

    /** 1 普通 / 2 情侣 / 3 IMAX / 4 杜比。 */
    private Integer hallType = 1;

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

    /**
     * 可选真实座位布局。为空时保持旧行为，生成完整 rowCount × colCount 座位网格。
     */
    @Valid
    @Size(max = 2560, message = "座位布局不能超过 40 × 64 个座位")
    private List<HallSeatLayoutItem> layout;
}
