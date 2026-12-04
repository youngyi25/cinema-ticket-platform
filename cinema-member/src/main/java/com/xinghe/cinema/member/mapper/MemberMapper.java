package com.xinghe.cinema.member.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.xinghe.cinema.member.entity.Member;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface MemberMapper extends BaseMapper<Member> {

    @Select("SELECT * FROM member WHERE username = #{username}")
    Member findByUsername(String username);

    @Select("SELECT * FROM member WHERE phone = #{phone}")
    Member findByPhone(String phone);
}
