package com.xinghe.cinema.member.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("member")
public class Member {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 登录用户名，全局唯一。 */
    private String username;

    /** BCrypt 哈希，永不返回给浏览器。 */
    @JsonIgnore
    private String passwordHash;

    /** USER / ADMIN。 */
    private String role;

    private String phone;

    private String nickname;

    /** 1 正常 / 0 禁用。 */
    private Integer status;

    private LocalDateTime createdAt;
}
