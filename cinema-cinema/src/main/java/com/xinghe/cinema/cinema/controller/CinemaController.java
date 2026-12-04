package com.xinghe.cinema.cinema.controller;

import com.xinghe.cinema.cinema.dto.HallCreateRequest;
import com.xinghe.cinema.cinema.dto.CinemaUpdateRequest;
import com.xinghe.cinema.cinema.dto.HallUpdateRequest;
import com.xinghe.cinema.cinema.entity.Cinema;
import com.xinghe.cinema.cinema.entity.Hall;
import com.xinghe.cinema.cinema.entity.Seat;
import com.xinghe.cinema.cinema.service.CinemaService;
import com.xinghe.cinema.cinema.service.HallService;
import com.xinghe.cinema.common.auth.AuthContext;
import com.xinghe.cinema.common.auth.AuthUser;
import com.xinghe.cinema.common.auth.RequireRole;
import com.xinghe.cinema.common.exception.BizException;
import com.xinghe.cinema.common.result.Result;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * cinema-service 对外接口。
 */
@RestController
@RequestMapping("/cinema")
public class CinemaController {

    private final CinemaService cinemaService;
    private final HallService hallService;

    public CinemaController(CinemaService cinemaService, HallService hallService) {
        this.cinemaService = cinemaService;
        this.hallService = hallService;
    }

    @GetMapping("/list")
    public Result<List<Cinema>> list() {
        return Result.ok(cinemaService.listAll());
    }

    @GetMapping("/{id}")
    public Result<Cinema> detail(@PathVariable Long id) {
        return Result.ok(cinemaService.getRequired(id));
    }

    @PostMapping
    @RequireRole("ADMIN")
    public Result<Cinema> create(@RequestBody Cinema cinema) {
        return Result.ok(cinemaService.create(cinema));
    }

    @PutMapping("/{id}")
    @RequireRole("ADMIN")
    public Result<Cinema> update(@PathVariable Long id, @Valid @RequestBody CinemaUpdateRequest req) {
        return Result.ok(cinemaService.update(id, req));
    }

    @PutMapping("/{id}/status")
    @RequireRole("ADMIN")
    public Result<Void> updateStatus(@PathVariable Long id, @RequestParam Integer status) {
        cinemaService.updateStatus(id, status);
        return Result.ok();
    }

    @GetMapping("/{cinemaId}/halls")
    public Result<List<Hall>> halls(@PathVariable Long cinemaId,
                                    @RequestParam(defaultValue = "false") boolean includeInactive,
                                    HttpSession session) {
        if (includeInactive) {
            AuthUser user = AuthContext.require(session);
            if (!AuthContext.isAdmin(user)) {
                throw new BizException(403, "仅管理员可查看停用影厅");
            }
        }
        return Result.ok(cinemaService.listHalls(cinemaId, includeInactive));
    }

    /** 建厅。未传 layout 时生成完整网格，传入时按真实座位坐标生成稀疏布局。 */
    @PostMapping("/hall")
    @RequireRole("ADMIN")
    public Result<Hall> createHall(@Valid @RequestBody HallCreateRequest req) {
        return Result.ok(hallService.createHall(req));
    }

    @GetMapping("/hall/{hallId}")
    public Result<Hall> hall(@PathVariable Long hallId) {
        return Result.ok(hallService.getForEdit(hallId));
    }

    @GetMapping("/hall/{hallId}/seats")
    public Result<List<Seat>> seats(@PathVariable Long hallId) {
        return Result.ok(hallService.listSeats(hallId));
    }

    @PutMapping("/hall/{hallId}")
    @RequireRole("ADMIN")
    public Result<Hall> updateHall(@PathVariable Long hallId, @Valid @RequestBody HallUpdateRequest req) {
        return Result.ok(hallService.updateHall(hallId, req));
    }

    @PutMapping("/hall/{hallId}/status")
    @RequireRole("ADMIN")
    public Result<Void> updateHallStatus(@PathVariable Long hallId, @RequestParam Integer status) {
        hallService.updateStatus(hallId, status);
        return Result.ok();
    }
}
