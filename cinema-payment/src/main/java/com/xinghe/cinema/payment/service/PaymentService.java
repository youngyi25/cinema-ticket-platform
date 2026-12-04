package com.xinghe.cinema.payment.service;

import com.xinghe.cinema.common.auth.AuthContext;
import com.xinghe.cinema.common.auth.AuthUser;
import com.xinghe.cinema.common.exception.BizException;
import com.xinghe.cinema.payment.callback.PaymentCallbackHandler;
import com.xinghe.cinema.payment.entity.Payment;
import com.xinghe.cinema.payment.mapper.PaymentMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * 支付服务。
 *
 * <p>没有真实渠道时用 MOCK 通道：下单时创建支付单，{@code /payment/{orderNo}/pay} 模拟渠道回调成功。
 * 回调处理与真实渠道走同一条路径（{@link #handleCallback}），所以「支付与释放撞车」的验证
 * 在 mock 下同样有效。</p>
 */
@Slf4j
@Service
public class PaymentService {

    private final PaymentMapper paymentMapper;
    private final ObjectProvider<PaymentCallbackHandler> handlerProvider;

    public PaymentService(PaymentMapper paymentMapper, ObjectProvider<PaymentCallbackHandler> handlerProvider) {
        this.paymentMapper = paymentMapper;
        this.handlerProvider = handlerProvider;
    }

    /** 下单时创建支付单（待支付）。 */
    public Payment createForOrder(Long orderId, Long memberId, String orderNo, BigDecimal amount) {
        Payment p = new Payment();
        p.setPayNo("P" + UUID.randomUUID().toString().replace("-", "").substring(0, 20).toUpperCase());
        p.setOrderId(orderId);
        p.setMemberId(memberId);
        p.setOrderNo(orderNo);
        p.setAmount(amount);
        p.setChannel("MOCK");
        p.setStatus(0);
        p.setCreatedAt(LocalDateTime.now());
        paymentMapper.insert(p);
        return p;
    }

    public Payment getByOrderNo(String orderNo) {
        Payment p = paymentMapper.findLatestByOrderNo(orderNo);
        if (p == null) {
            throw new BizException("支付单不存在: " + orderNo);
        }
        return p;
    }

    public Payment getByPayNo(String payNo) {
        Payment p = paymentMapper.findByPayNo(payNo);
        if (p == null) {
            throw new BizException("支付单不存在: " + payNo);
        }
        return p;
    }

    public Payment assertOwnerOrAdmin(String orderNo, AuthUser user) {
        Payment payment = getByOrderNo(orderNo);
        if (!AuthContext.isAdmin(user) && !Objects.equals(payment.getMemberId(), user.id())) {
            throw new BizException(403, "无权访问该支付单");
        }
        return payment;
    }

    /**
     * 渠道回调统一入口。
     * 幂等：支付单成功仍然重新驱动订单处理，用于 PAID -> ISSUED 的中断恢复。
     */
    public PaymentCallbackHandler.CallbackResult handleCallback(String orderNo, String payNo,
                                                                BigDecimal amount, String channel) {
        if (orderNo == null || orderNo.isBlank() || payNo == null || payNo.isBlank() || amount == null) {
            return PaymentCallbackHandler.CallbackResult.fail("支付回调参数不完整");
        }
        Payment payment = paymentMapper.findLatestByOrderNo(orderNo);
        if (payment == null) {
            return PaymentCallbackHandler.CallbackResult.fail("支付单不存在: " + orderNo);
        }
        if (!Objects.equals(orderNo, payment.getOrderNo())) {
            return PaymentCallbackHandler.CallbackResult.fail("支付单与订单号不一致");
        }
        if (payment.getAmount().compareTo(amount) != 0) {
            log.warn("回调金额不一致 orderNo={} expect={} actual={}", orderNo, payment.getAmount(), amount);
            return PaymentCallbackHandler.CallbackResult.fail("回调金额与支付单不一致");
        }

        String effectiveChannel = channel == null || channel.isBlank()
                ? payment.getChannel()
                : channel.trim().toUpperCase(Locale.ROOT);
        if (!effectiveChannel.equalsIgnoreCase(payment.getChannel())) {
            return PaymentCallbackHandler.CallbackResult.fail("支付渠道与支付单不一致");
        }
        String effectivePayNo = payNo.trim();
        Payment occupied = paymentMapper.findByChannelPayNo(effectivePayNo);
        if (occupied != null && !Objects.equals(occupied.getId(), payment.getId())) {
            return PaymentCallbackHandler.CallbackResult.fail("渠道流水号已被其他支付单占用");
        }
        if (payment.getChannelPayNo() != null && !effectivePayNo.equals(payment.getChannelPayNo())) {
            return PaymentCallbackHandler.CallbackResult.fail("同一支付单的回调流水号不一致");
        }

        if (payment.getStatus() == null || payment.getStatus() != 1) {
            if (payment.getStatus() != 0) {
                return PaymentCallbackHandler.CallbackResult.fail("支付单当前状态不可支付");
            }
            int rows;
            try {
                rows = paymentMapper.markSuccess(payment.getId(), effectiveChannel, effectivePayNo);
            } catch (DuplicateKeyException e) {
                return PaymentCallbackHandler.CallbackResult.fail("渠道流水号重复");
            }
            if (rows == 0) {
                Payment fresh = paymentMapper.selectById(payment.getId());
                if (fresh == null || fresh.getStatus() == null || fresh.getStatus() != 1) {
                    return PaymentCallbackHandler.CallbackResult.fail("支付单状态已变更");
                }
            }
        }

        return dispatch(orderNo, effectivePayNo, amount);
    }

    private PaymentCallbackHandler.CallbackResult dispatch(String orderNo, String payNo, BigDecimal amount) {
        PaymentCallbackHandler handler = handlerProvider.getIfAvailable();
        if (handler == null) {
            throw new BizException("支付回调处理器未装配");
        }
        return handler.onPaySuccess(orderNo, payNo, amount);
    }

    /** 模拟渠道：直接以本地支付单号回调。 */
    public PaymentCallbackHandler.CallbackResult mockPay(String orderNo) {
        Payment p = getByOrderNo(orderNo);
        return handleCallback(orderNo, p.getPayNo(), p.getAmount(), "MOCK");
    }
}
