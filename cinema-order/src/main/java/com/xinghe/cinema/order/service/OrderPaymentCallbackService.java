package com.xinghe.cinema.order.service;

import com.xinghe.cinema.common.constant.CinemaConstants;
import com.xinghe.cinema.common.enums.OrderStatus;
import com.xinghe.cinema.common.exception.BizException;
import com.xinghe.cinema.member.service.MemberService;
import com.xinghe.cinema.order.entity.Order;
import com.xinghe.cinema.order.entity.OrderItem;
import com.xinghe.cinema.order.entity.RefundRecord;
import com.xinghe.cinema.order.mapper.OrderItemMapper;
import com.xinghe.cinema.order.mapper.OrderMapper;
import com.xinghe.cinema.order.mapper.RefundRecordMapper;
import com.xinghe.cinema.order.support.SeatSupport;
import com.xinghe.cinema.payment.callback.PaymentCallbackHandler;
import com.xinghe.cinema.payment.service.RefundService;
import com.xinghe.cinema.schedule.entity.Session;
import com.xinghe.cinema.schedule.service.SessionService;
import com.xinghe.cinema.ticket.dto.SeatPrice;
import com.xinghe.cinema.ticket.service.TicketService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 支付成功后的订单处理（文档 4.3，本项目资金安全的核心）。
 *
 * <p>时序问题：支付回调与超时释放同时 CAS 同一行，只有一个能成功。</p>
 * <ul>
 *   <li>支付先赢 → 释放的 CAS 影响 0 行，跳过，座位保留；</li>
 *   <li>释放先赢 → 支付回调的 CAS 影响 0 行，此时**钱已收、座位已没**，必须立即退款。</li>
 * </ul>
 */
@Slf4j
@Service
public class OrderPaymentCallbackService implements PaymentCallbackHandler {

    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final TicketService ticketService;
    private final RefundService paymentRefundService;
    private final RefundRecordMapper refundRecordMapper;
    private final MemberService memberService;
    private final SessionService sessionService;
    private final SeatReleaseTaskService seatReleaseTaskService;

    public OrderPaymentCallbackService(OrderMapper orderMapper, OrderItemMapper orderItemMapper,
                                       TicketService ticketService, RefundService paymentRefundService,
                                       RefundRecordMapper refundRecordMapper, MemberService memberService,
                                       SessionService sessionService,
                                       SeatReleaseTaskService seatReleaseTaskService) {
        this.orderMapper = orderMapper;
        this.orderItemMapper = orderItemMapper;
        this.ticketService = ticketService;
        this.paymentRefundService = paymentRefundService;
        this.refundRecordMapper = refundRecordMapper;
        this.memberService = memberService;
        this.sessionService = sessionService;
        this.seatReleaseTaskService = seatReleaseTaskService;
    }

    @Override
    public CallbackResult onPaySuccess(String orderNo, String payNo, BigDecimal amount) {
        Order order = orderMapper.findByOrderNo(orderNo);
        if (order == null) {
            return CallbackResult.fail("订单不存在: " + orderNo);
        }
        if (order.getPayAmount().compareTo(amount) != 0) {
            log.warn("订单金额与支付金额不一致 orderNo={} order={} pay={}", orderNo, order.getPayAmount(), amount);
            return CallbackResult.fail("支付金额与订单金额不一致");
        }
        int status = order.getStatus() == null ? 0 : order.getStatus();
        if (status == OrderStatus.PAID.getCode() || status == OrderStatus.ISSUED.getCode()) {
            return recoverIssued(order, payNo);
        }
        if (status == OrderStatus.CANCELED.getCode()) {
            return refundCanceledPayment(order,
                    "PAYMENT_RECOVERY:" + order.getId(), CinemaConstants.MSG_ORDER_CANCELED_REFUND);
        }
        if (status == OrderStatus.REFUNDING.getCode() || status == OrderStatus.REFUNDED.getCode()) {
            return CallbackResult.ok("订单已进入退款流程，重复回调已忽略");
        }
        if (status == OrderStatus.CHANGED.getCode()) {
            return CallbackResult.ok("订单已改签，重复回调已忽略");
        }

        int rows = orderMapper.markPaid(order.getId(), payNo);
        if (rows == 0) {
            Order fresh = orderMapper.selectById(order.getId());
            return handleCasFailure(fresh, orderNo);
        }

        Order paid = orderMapper.selectById(order.getId());
        return recoverIssued(paid != null ? paid : order, payNo);
    }

    /** CAS 失败分支：区分「已支付」与「已被取消」。 */
    private CallbackResult handleCasFailure(Order fresh, String orderNo) {
        if (fresh == null) {
            return CallbackResult.fail("订单不存在: " + orderNo);
        }
        int status = fresh.getStatus() == null ? 0 : fresh.getStatus();
        if (status == OrderStatus.CANCELED.getCode()) {
            log.warn("支付与超时释放撞车，释放先赢，立即退款 orderNo={}", orderNo);
            return refundCanceledPayment(fresh,
                    "PAYMENT_RECOVERY:" + fresh.getId(), CinemaConstants.MSG_ORDER_CANCELED_REFUND);
        }
        if (status == OrderStatus.PAID.getCode() || status == OrderStatus.ISSUED.getCode()) {
            return recoverIssued(fresh, fresh.getPayNo());
        }
        if (status == OrderStatus.REFUNDING.getCode() || status == OrderStatus.REFUNDED.getCode()
                || status == OrderStatus.CHANGED.getCode()) {
            return CallbackResult.ok("订单已处理，重复回调已忽略");
        }
        log.warn("订单状态不可支付 orderNo={} status={}", orderNo, fresh.getStatus());
        return CallbackResult.fail("订单当前状态不可支付：" + OrderStatus.of(fresh.getStatus()).getDesc());
    }

    private CallbackResult recoverIssued(Order order, String payNo) {
        try {
            issueTickets(order);
            if (order.getStatus() != null && order.getStatus() == OrderStatus.PAID.getCode()) {
                if (orderMapper.markIssued(order.getId()) == 1) {
                    order = orderMapper.selectById(order.getId());
                }
            }
            log.info("支付成功并出票 orderNo={} payNo={}", order.getOrderNo(), payNo);
            return CallbackResult.ok("支付成功，已出票");
        } catch (Exception e) {
            log.error("出票失败，发起全额退款 orderNo={}", order.getOrderNo(), e);
            try {
                refundAndClose(order, order.getPayAmount(), BigDecimal.ZERO,
                        "出票失败，款项原路退回", "ISSUE_FAILURE:" + order.getId());
                return CallbackResult.ok("出票失败，已登记全额退款");
            } catch (Exception refundError) {
                log.error("出票失败后的退款登记也失败，等待回调重试 orderNo={}", order.getOrderNo(), refundError);
                return CallbackResult.fail("出票失败且退款登记未完成，请重试");
            }
        }
    }

    /**
     * Reconciliation repair entry point. It deliberately reuses the callback path so
     * ticket insertion and PAID -> ISSUED recovery keep the same idempotency rules.
     */
    public CallbackResult repairPaidWithoutTicket(String orderNo) {
        Order order = orderMapper.findByOrderNo(orderNo);
        if (order == null) {
            return CallbackResult.fail("订单不存在: " + orderNo);
        }
        int status = order.getStatus() == null ? 0 : order.getStatus();
        if (status != OrderStatus.PAID.getCode() && status != OrderStatus.ISSUED.getCode()) {
            return CallbackResult.fail("仅已支付或已出票订单可执行出票修复");
        }
        String payNo = order.getPayNo() == null || order.getPayNo().isBlank()
                ? "REPAIR-" + order.getId()
                : order.getPayNo();
        return recoverIssued(order, payNo);
    }

    private CallbackResult refundCanceledPayment(Order order, String bizKey, String message) {
        try {
            refundAndClose(order, order.getPayAmount(), BigDecimal.ZERO, message, bizKey);
            return CallbackResult.ok("订单已取消，款项已退回");
        } catch (Exception e) {
            log.error("取消订单的支付退款登记失败 orderNo={}", order.getOrderNo(), e);
            return CallbackResult.fail("订单已取消，退款登记未完成，请重试");
        }
    }

    private void issueTickets(Order order) {
        List<OrderItem> items = orderItemMapper.listByOrder(order.getId());
        List<SeatPrice> seatPrices = new ArrayList<>(items.size());
        for (OrderItem item : items) {
            seatPrices.add(new SeatPrice(item.getSeatId(), item.getPrice()));
        }
        ticketService.issue(order.getId(), order.getSessionId(), seatPrices);
    }

    /** 全额/部分退款 + 记录退款单。订单已取消时不再改状态。 */
    private void refundAndClose(Order order, BigDecimal amount, BigDecimal fee, String reason, String bizKey) {
        paymentRefundService.refund(order.getId(), order.getOrderNo(), amount, fee, reason, bizKey);

        RefundRecord rr = refundRecordMapper.findByBizKey(bizKey);
        if (rr == null) {
            rr = new RefundRecord();
            rr.setOrderId(order.getId());
            rr.setOrderNo(order.getOrderNo());
            rr.setApplyAmount(order.getPayAmount());
            rr.setFeeRate(BigDecimal.ZERO);
            rr.setFee(fee);
            rr.setRefundAmount(amount);
            rr.setReason(reason);
            rr.setBizKey(bizKey);
            rr.setStatus(1);
            rr.setCreatedAt(LocalDateTime.now());
            try {
                refundRecordMapper.insert(rr);
            } catch (DuplicateKeyException e) {
                rr = refundRecordMapper.findByBizKey(bizKey);
                if (rr == null) {
                    throw e;
                }
            }
        } else if (rr.getStatus() == null || rr.getStatus() != 1) {
            rr.setStatus(1);
            refundRecordMapper.updateStatus(rr);
        }

        // 已支付 → 退票中；退票中 → 已退票（含出票失败场景）
        int s = order.getStatus() == null ? 0 : order.getStatus();
        if (s == OrderStatus.PAID.getCode() || s == OrderStatus.ISSUED.getCode()) {
            if (orderMapper.markRefunding(order.getId()) == 1) {
                orderMapper.markRefunded(order.getId());
            }
        } else if (s == OrderStatus.REFUNDING.getCode()) {
            orderMapper.markRefunded(order.getId());
        }

        List<Long> seatIds = SeatSupport.parseIds(order.getSeatIds());
        try {
            Session session = sessionService.getRequired(order.getSessionId());
            ticketService.revoke(order.getId(), session.getId(), session.getHallId());
            ticketService.releaseSeats(session.getId(), session.getHallId(), seatIds);
        } catch (Exception e) {
            log.error("退款后释放座位失败 orderNo={}，登记补偿", order.getOrderNo(), e);
            try {
                Session session = sessionService.getRequired(order.getSessionId());
                seatReleaseTaskService.enqueue(SeatReleaseTaskService.SOURCE_REFUND, order.getId(),
                        order.getOrderNo(), session.getId(), session.getHallId(),
                        seatIds, e.getMessage());
            } catch (Exception taskError) {
                log.error("登记退款座位补偿失败 orderNo={}", order.getOrderNo(), taskError);
            }
        }
        memberService.releaseCoupon(order.getCouponId(), order.getId());
    }
}
