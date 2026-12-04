package com.xinghe.cinema.movie.controller;

import com.xinghe.cinema.common.auth.AuthContext;
import com.xinghe.cinema.common.auth.AuthUser;
import com.xinghe.cinema.common.auth.RequireRole;
import com.xinghe.cinema.common.exception.BizException;
import com.xinghe.cinema.common.result.Result;
import com.xinghe.cinema.movie.entity.Movie;
import com.xinghe.cinema.movie.service.MovieService;
import jakarta.servlet.http.HttpSession;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.util.List;

/**
 * movie-service 对外接口。
 */
@RestController
@RequestMapping("/movie")
public class MovieController {

    private final MovieService movieService;

    public MovieController(MovieService movieService) {
        this.movieService = movieService;
    }

    @GetMapping("/list")
    public Result<List<Movie>> list(@RequestParam(defaultValue = "true") boolean onShelfOnly,
                                    HttpSession session) {
        if (!onShelfOnly) {
            AuthUser user = AuthContext.require(session);
            if (!AuthContext.isAdmin(user)) {
                throw new BizException(403, "仅管理员可查看下架影片");
            }
        }
        return Result.ok(onShelfOnly ? movieService.listOnShelf() : movieService.listAll());
    }

    @GetMapping("/search")
    public Result<List<Movie>> search(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String genre,
            @RequestParam(required = false) String language,
            @RequestParam(required = false) BigDecimal minRating,
            @RequestParam(defaultValue = "latest") String sort) {
        return Result.ok(movieService.search(keyword, genre, language, minRating, sort));
    }

    @GetMapping("/{id}")
    public Result<Movie> detail(@PathVariable Long id) {
        return Result.ok(movieService.getRequired(id));
    }

    @PostMapping
    @RequireRole("ADMIN")
    public Result<Movie> create(@RequestBody Movie movie) {
        return Result.ok(movieService.create(movie));
    }

    @PutMapping("/{id}")
    @RequireRole("ADMIN")
    public Result<Movie> update(@PathVariable Long id, @RequestBody Movie movie) {
        return Result.ok(movieService.update(id, movie));
    }

    @PutMapping("/{id}/status")
    @RequireRole("ADMIN")
    public Result<Void> updateStatus(@PathVariable Long id, @RequestParam Integer status) {
        movieService.updateStatus(id, status);
        return Result.ok();
    }

    @PostMapping("/poster")
    @RequireRole("ADMIN")
    public Result<String> uploadPoster(@RequestParam("file") MultipartFile file) {
        return Result.ok(movieService.storePoster(file));
    }
}
