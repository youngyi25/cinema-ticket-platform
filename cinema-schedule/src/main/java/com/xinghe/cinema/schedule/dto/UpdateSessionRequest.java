package com.xinghe.cinema.schedule.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 场次编辑请求。结束时间仍由服务端按片长与影院清场时长重新计算。
 */
@Data
public class UpdateSessionRequest {

    @NotNull(message = "影院不能为空")
    private Long cinemaId;

    @NotNull(message = "影厅不能为空")
    private Long hallId;

    @NotNull(message = "影片不能为空")
    private Long movieId;

    @NotNull(message = "开场时间不能为空")
    private LocalDateTime startTime;

    @NotNull(message = "基础票价不能为空")
    @DecimalMin(value = "0.01", message = "基础票价必须大于 0")
    private BigDecimal basePrice;

    /** 不传时保留原场次绑定的价格版本。 */
    private Long priceVersion;
}
