package com.xinghe.cinema.movie.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.xinghe.cinema.common.exception.BizException;
import com.xinghe.cinema.movie.entity.Movie;
import com.xinghe.cinema.movie.mapper.MovieMapper;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * 影片服务：上下架与基础信息维护。
 */
@Service
public class MovieService {

    private final MovieMapper movieMapper;
    private final PosterStorageService posterStorageService;

    public MovieService(MovieMapper movieMapper, PosterStorageService posterStorageService) {
        this.movieMapper = movieMapper;
        this.posterStorageService = posterStorageService;
    }

    public Movie getRequired(Long id) {
        Movie m = movieMapper.selectById(id);
        if (m == null) {
            throw new BizException("影片不存在: " + id);
        }
        return m;
    }

    /** 排片时只允许使用已上架影片。 */
    public Movie getOnShelfRequired(Long id) {
        Movie m = getRequired(id);
        if (m.getStatus() == null || m.getStatus() != 1) {
            throw new BizException("影片已下架: " + m.getName());
        }
        if (m.getDurationMinutes() == null || m.getDurationMinutes() <= 0) {
            throw new BizException("影片片长未配置: " + m.getName());
        }
        return m;
    }

    public List<Movie> listOnShelf() {
        return movieMapper.selectList(Wrappers.<Movie>lambdaQuery().eq(Movie::getStatus, 1)
                .orderByDesc(Movie::getId));
    }

    public List<Movie> listAll() {
        return movieMapper.selectList(Wrappers.<Movie>lambdaQuery().orderByDesc(Movie::getId));
    }

    /**
     * 用户端影片搜索。数据量适合直接使用 MySQL LIKE，不额外引入搜索引擎。
     */
    public List<Movie> search(String keyword, String genre, String language, BigDecimal minRating, String sort) {
        String normalizedKeyword = normalizeSearchText(keyword, "搜索关键词", 64);
        String normalizedGenre = normalizeSearchText(genre, "影片类型", 64);
        String normalizedLanguage = normalizeSearchText(language, "影片语言", 32);
        if (minRating != null) {
            requireRating(minRating);
        }
        String normalizedSort = normalizeSort(sort);

        var query = Wrappers.<Movie>lambdaQuery().eq(Movie::getStatus, 1);
        if (normalizedKeyword != null) {
            query.and(wrapper -> wrapper
                    .like(Movie::getName, normalizedKeyword)
                    .or().like(Movie::getDirector, normalizedKeyword)
                    .or().like(Movie::getActors, normalizedKeyword)
                    .or().like(Movie::getGenre, normalizedKeyword));
        }
        if (normalizedGenre != null) {
            query.like(Movie::getGenre, normalizedGenre);
        }
        if (normalizedLanguage != null) {
            query.like(Movie::getLanguage, normalizedLanguage);
        }
        if (minRating != null) {
            query.ge(Movie::getRating, minRating);
        }

        return movieMapper.selectList(query).stream()
                .sorted(comparatorFor(normalizedSort))
                .toList();
    }

    public Movie create(Movie movie) {
        movie.setId(null);
        movie.setName(requireText(movie.getName(), "影片名称", 64));
        requireDuration(movie.getDurationMinutes());
        normalizeProfile(movie);
        if (movie.getStatus() == null) {
            movie.setStatus(1);
        } else {
            requireStatus(movie.getStatus());
        }
        movie.setCreatedAt(LocalDateTime.now());
        movieMapper.insert(movie);
        return movie;
    }

    public Movie update(Long id, Movie changes) {
        Movie movie = getRequired(id);
        if (changes.getName() != null) {
            movie.setName(requireText(changes.getName(), "影片名称", 64));
        }
        if (changes.getDurationMinutes() != null) {
            requireDuration(changes.getDurationMinutes());
            movie.setDurationMinutes(changes.getDurationMinutes());
        }
        applyOptionalText(changes.getGenre(), "影片类型", 64, movie::setGenre);
        applyOptionalText(changes.getLanguage(), "影片语言", 32, movie::setLanguage);
        applyOptionalText(changes.getCountry(), "制片地区", 64, movie::setCountry);
        applyOptionalText(changes.getDirector(), "导演", 64, movie::setDirector);
        applyOptionalText(changes.getActors(), "演员", 255, movie::setActors);
        applyOptionalText(changes.getPosterUrl(), "海报地址", 255, movie::setPosterUrl);
        applyOptionalText(changes.getSynopsis(), "剧情简介", 1000, movie::setSynopsis);
        if (changes.getRating() != null) {
            requireRating(changes.getRating());
            movie.setRating(changes.getRating());
        }
        if (changes.getReleaseDate() != null) {
            movie.setReleaseDate(changes.getReleaseDate());
        }
        if (changes.getStatus() != null) {
            requireStatus(changes.getStatus());
            movie.setStatus(changes.getStatus());
        }
        validatePosterUrl(movie.getPosterUrl());
        movieMapper.updateById(movie);
        return movie;
    }

    public void updateStatus(Long id, Integer status) {
        requireStatus(status);
        Movie m = getRequired(id);
        m.setStatus(status);
        movieMapper.updateById(m);
    }

    public String storePoster(MultipartFile file) {
        return posterStorageService.store(file);
    }

    private void normalizeProfile(Movie movie) {
        movie.setGenre(normalizeOptionalText(movie.getGenre(), "影片类型", 64));
        movie.setLanguage(normalizeOptionalText(movie.getLanguage(), "影片语言", 32));
        movie.setCountry(normalizeOptionalText(movie.getCountry(), "制片地区", 64));
        movie.setDirector(normalizeOptionalText(movie.getDirector(), "导演", 64));
        movie.setActors(normalizeOptionalText(movie.getActors(), "演员", 255));
        movie.setPosterUrl(normalizeOptionalText(movie.getPosterUrl(), "海报地址", 255));
        movie.setSynopsis(normalizeOptionalText(movie.getSynopsis(), "剧情简介", 1000));
        if (movie.getRating() != null) {
            requireRating(movie.getRating());
        }
        validatePosterUrl(movie.getPosterUrl());
    }

    private void applyOptionalText(String value, String label, int maxLength, Consumer<String> setter) {
        if (value != null) {
            setter.accept(normalizeOptionalText(value, label, maxLength));
        }
    }

    private String requireText(String value, String label, int maxLength) {
        String normalized = normalizeOptionalText(value, label, maxLength);
        if (normalized == null) {
            throw new BizException(label + "不能为空");
        }
        return normalized;
    }

    private String normalizeOptionalText(String value, String label, int maxLength) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim();
        if (normalized.isEmpty()) {
            return null;
        }
        if (normalized.length() > maxLength) {
            throw new BizException(label + "不能超过 " + maxLength + " 个字符");
        }
        return normalized;
    }

    private String normalizeSearchText(String value, String label, int maxLength) {
        return normalizeOptionalText(value, label, maxLength);
    }

    private String normalizeSort(String sort) {
        String normalized = sort == null || sort.isBlank()
                ? "latest"
                : sort.trim().toLowerCase(Locale.ROOT);
        if (!normalized.equals("latest") && !normalized.equals("rating") && !normalized.equals("release")) {
            throw new BizException("影片排序方式不正确");
        }
        return normalized;
    }

    private Comparator<Movie> comparatorFor(String sort) {
        Comparator<Movie> byId = Comparator.comparing(
                Movie::getId, Comparator.nullsLast(Comparator.reverseOrder()));
        if (sort.equals("rating")) {
            return Comparator.comparing(
                            Movie::getRating, Comparator.nullsLast(Comparator.reverseOrder()))
                    .thenComparing(Movie::getReleaseDate, Comparator.nullsLast(Comparator.reverseOrder()))
                    .thenComparing(byId);
        }
        if (sort.equals("release")) {
            return Comparator.comparing(
                            Movie::getReleaseDate, Comparator.nullsLast(Comparator.reverseOrder()))
                    .thenComparing(Movie::getRating, Comparator.nullsLast(Comparator.reverseOrder()))
                    .thenComparing(byId);
        }
        return byId;
    }

    private void requireDuration(Integer durationMinutes) {
        if (durationMinutes == null || durationMinutes <= 0 || durationMinutes > 600) {
            throw new BizException("影片片长必须在 1-600 分钟之间");
        }
    }

    private void requireRating(BigDecimal rating) {
        if (rating.compareTo(BigDecimal.ZERO) < 0 || rating.compareTo(BigDecimal.TEN) > 0) {
            throw new BizException("影片评分必须在 0-10 之间");
        }
    }

    private void requireStatus(Integer status) {
        if (status == null || (status != 0 && status != 1)) {
            throw new BizException("影片状态只能是上架或下架");
        }
    }

    private void validatePosterUrl(String posterUrl) {
        if (posterUrl == null) {
            return;
        }
        if (!posterUrl.startsWith("/assets/")
                && !posterUrl.startsWith("/media/posters/")
                && !posterUrl.startsWith("https://")
                && !posterUrl.startsWith("http://")) {
            throw new BizException("海报地址格式不正确");
        }
    }
}
