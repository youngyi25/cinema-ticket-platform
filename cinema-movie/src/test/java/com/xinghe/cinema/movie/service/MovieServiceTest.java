package com.xinghe.cinema.movie.service;

import com.xinghe.cinema.common.exception.BizException;
import com.xinghe.cinema.movie.entity.Movie;
import com.xinghe.cinema.movie.mapper.MovieMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MovieServiceTest {

    private final MovieMapper movieMapper = mock(MovieMapper.class);
    private final PosterStorageService posterStorageService = mock(PosterStorageService.class);
    private final MovieService movieService = new MovieService(movieMapper, posterStorageService);

    @Test
    void createsMovieWithCompleteNormalizedProfile() {
        Movie movie = new Movie();
        movie.setName("  流浪地球3  ");
        movie.setDurationMinutes(130);
        movie.setGenre(" 科幻 / 冒险 ");
        movie.setLanguage(" 汉语普通话 ");
        movie.setCountry(" 中国大陆 ");
        movie.setRating(new BigDecimal("8.8"));
        movie.setSynopsis(" 人类团结自救。 ");
        movie.setPosterUrl(" /media/posters/example.png ");

        Movie created = movieService.create(movie);

        assertThat(created.getName()).isEqualTo("流浪地球3");
        assertThat(created.getGenre()).isEqualTo("科幻 / 冒险");
        assertThat(created.getLanguage()).isEqualTo("汉语普通话");
        assertThat(created.getCountry()).isEqualTo("中国大陆");
        assertThat(created.getSynopsis()).isEqualTo("人类团结自救。");
        assertThat(created.getPosterUrl()).isEqualTo("/media/posters/example.png");
        assertThat(created.getStatus()).isEqualTo(1);
        assertThat(created.getCreatedAt()).isNotNull();
        verify(movieMapper).insert(created);
    }

    @Test
    void rejectsBlankMovieNameBeforeInsert() {
        Movie movie = new Movie();
        movie.setName(" ");
        movie.setDurationMinutes(120);

        assertThatThrownBy(() -> movieService.create(movie))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("影片名称不能为空");
        verify(movieMapper, never()).insert(movie);
    }

    @Test
    void rejectsRatingOutsideDisplayRange() {
        Movie existing = new Movie();
        existing.setId(1L);
        existing.setName("测试影片");
        existing.setDurationMinutes(120);
        when(movieMapper.selectById(1L)).thenReturn(existing);

        Movie changes = new Movie();
        changes.setRating(new BigDecimal("10.1"));

        assertThatThrownBy(() -> movieService.update(1L, changes))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("0-10");
    }

    @Test
    void searchSortsByRatingAndKeepsUnratedMoviesLast() {
        Movie low = movie(1L, "低分影片", "7.2");
        Movie high = movie(2L, "高分影片", "9.1");
        Movie unrated = movie(3L, "暂无评分", null);
        when(movieMapper.selectList(any())).thenReturn(List.of(low, unrated, high));

        List<Movie> result = movieService.search(null, null, null, null, "rating");

        assertThat(result).extracting(Movie::getId).containsExactly(2L, 1L, 3L);
        verify(movieMapper).selectList(any());
    }

    @Test
    void searchRejectsUnknownSortMode() {
        assertThatThrownBy(() -> movieService.search(null, null, null, null, "popular"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("排序方式");
        verify(movieMapper, never()).selectList(any());
    }

    private Movie movie(Long id, String name, String rating) {
        Movie movie = new Movie();
        movie.setId(id);
        movie.setName(name);
        movie.setStatus(1);
        movie.setRating(rating == null ? null : new BigDecimal(rating));
        return movie;
    }
}
