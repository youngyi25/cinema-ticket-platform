package com.xinghe.cinema.cinema.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 影院资料编辑请求。营业状态继续由独立接口维护。
 */
@Data
public class CinemaUpdateRequest {

    @NotBlank(message = "影院名称不能为空")
    @Size(max = 64, message = "影院名称不能超过 64 个字符")
    private String name;

    @NotBlank(message = "城市编码不能为空")
    @Size(max = 16, message = "城市编码不能超过 16 个字符")
    private String cityCode;

    @NotBlank(message = "影院地址不能为空")
    @Size(max = 255, message = "影院地址不能超过 255 个字符")
    private String address;

    @NotNull(message = "清场分钟不能为空")
    @Min(value = 0, message = "清场分钟不能小于 0")
    @Max(value = 120, message = "清场分钟不能超过 120")
    private Integer cleanupMinutes;
}
