package com.xinghe.cinema.payment.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.xinghe.cinema.payment.entity.Payment;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface PaymentMapper extends BaseMapper<Payment> {

    @Select("SELECT * FROM payment WHERE pay_no = #{payNo}")
    Payment findByPayNo(String payNo);

    @Select("SELECT * FROM payment WHERE order_no = #{orderNo} ORDER BY id DESC LIMIT 1")
    Payment findLatestByOrderNo(String orderNo);

    @Select("SELECT * FROM payment WHERE channel_pay_no = #{channelPayNo} LIMIT 1")
    Payment findByChannelPayNo(String channelPayNo);

    /** 支付成功的幂等 CAS：只有待支付才能转成功，并绑定渠道流水号。 */
    @Update("UPDATE payment SET status = 1, channel = #{channel}, channel_pay_no = #{channelPayNo}, " +
            "paid_at = NOW() WHERE id = #{id} AND status = 0")
    int markSuccess(@Param("id") Long id, @Param("channel") String channel,
                    @Param("channelPayNo") String channelPayNo);
}
