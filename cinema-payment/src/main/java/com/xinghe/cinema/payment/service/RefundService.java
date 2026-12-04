package com.xinghe.cinema.payment.service;

import com.xinghe.cinema.common.enums.RefundStatus;
import com.xinghe.cinema.common.exception.BizException;
import com.xinghe.cinema.payment.entity.Refund;
import com.xinghe.cinema.payment.mapper.RefundMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * 退款服务。mock 通道下同步置为「退款成功」，真实渠道需接入异步退款通知。
 */
@Slf4j
@Service
public class RefundService {

    private final RefundMapper refundMapper;

    public RefundService(RefundMapper refundMapper) {
        this.refundMapper = refundMapper;
    }

    /**
     * 使用稳定业务键发起退款。相同业务键只会生成一条资金流水，
     * 回调重放、补偿任务和用户重试都走这里。
     */
    public Refund refund(Long orderId, String orderNo, BigDecimal amount, BigDecimal fee,
                         String reason, String bizKey) {
        if (bizKey == null || bizKey.isBlank()) {
            throw new IllegalArgumentException("bizKey must not be blank");
        }
        Refund existing = refundMapper.findByBizKey(bizKey);
        if (existing != null) {
            return assertSameOperation(existing, orderId, orderNo, amount, fee);
        }
        Refund r = new Refund();
        r.setRefundNo("R" + UUID.randomUUID().toString().replace("-", "").substring(0, 20).toUpperCase());
        r.setOrderId(orderId);
        r.setOrderNo(orderNo);
        r.setAmount(amount);
        r.setFee(fee);
        r.setReason(reason);
        r.setBizKey(bizKey);
        r.setStatus(RefundStatus.SUCCESS.getCode());
        r.setCreatedAt(LocalDateTime.now());
        r.setRefundedAt(LocalDateTime.now());
        try {
            refundMapper.insert(r);
        } catch (DuplicateKeyException e) {
            Refund winner = refundMapper.findByBizKey(bizKey);
            if (winner != null) {
                return assertSameOperation(winner, orderId, orderNo, amount, fee);
            }
            throw e;
        }
        log.info("退款完成 orderNo={} amount={} fee={} reason={}", orderNo, amount, fee, reason);
        return r;
    }

    public List<Refund> listByOrderNo(String orderNo) {
        return refundMapper.listByOrderNo(orderNo);
    }

    /**
     * A stable key must identify exactly one financial operation. Reusing it for
     * another order or amount would silently suppress a real refund.
     */
    private Refund assertSameOperation(Refund existing, Long orderId, String orderNo,
                                       BigDecimal amount, BigDecimal fee) {
        boolean sameOrder = existing.getOrderId() != null && existing.getOrderId().equals(orderId);
        boolean sameOrderNo = existing.getOrderNo() != null && existing.getOrderNo().equals(orderNo);
        boolean sameAmount = sameMoney(existing.getAmount(), amount);
        boolean sameFee = sameMoney(existing.getFee(), fee);
        if (!sameOrder || !sameOrderNo || !sameAmount || !sameFee) {
            throw new BizException(409, "退款业务键已被其他退款参数占用: " + existing.getBizKey());
        }
        return existing;
    }

    private boolean sameMoney(BigDecimal left, BigDecimal right) {
        BigDecimal a = left == null ? BigDecimal.ZERO : left;
        BigDecimal b = right == null ? BigDecimal.ZERO : right;
        return a.compareTo(b) == 0;
    }
}
