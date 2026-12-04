package com.xinghe.cinema.order.controller;

import com.xinghe.cinema.common.auth.RequireRole;
import com.xinghe.cinema.common.result.Result;
import com.xinghe.cinema.order.dto.AdminDashboardVO;
import com.xinghe.cinema.order.dto.AdminOrderRowVO;
import com.xinghe.cinema.order.dto.PageResult;
import com.xinghe.cinema.order.dto.ReconcileReport;
import com.xinghe.cinema.order.dto.RepairRequest;
import com.xinghe.cinema.order.dto.RepairResult;
import com.xinghe.cinema.order.entity.RefundRecord;
import com.xinghe.cinema.order.service.AdminOrderService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/order/admin")
@RequireRole("ADMIN")
public class AdminOrderController {

    private final AdminOrderService adminOrderService;

    public AdminOrderController(AdminOrderService adminOrderService) {
        this.adminOrderService = adminOrderService;
    }

    @GetMapping("/dashboard")
    public Result<AdminDashboardVO> dashboard() {
        return Result.ok(adminOrderService.dashboard());
    }

    @GetMapping("/orders")
    public Result<PageResult<AdminOrderRowVO>> orders(
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) Long memberId,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return Result.ok(adminOrderService.orders(status, memberId, keyword, page, size));
    }

    @GetMapping("/refunds")
    public Result<PageResult<RefundRecord>> refunds(
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return Result.ok(adminOrderService.refunds(status, keyword, page, size));
    }

    @GetMapping("/reconcile/issues")
    public Result<ReconcileReport> issues() {
        return Result.ok(adminOrderService.issues());
    }

    @PostMapping("/repair")
    public Result<RepairResult> repair(@RequestBody RepairRequest request) {
        return Result.ok(adminOrderService.repair(request));
    }
}
