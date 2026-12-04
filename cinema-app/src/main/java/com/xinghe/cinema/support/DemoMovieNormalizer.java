package com.xinghe.cinema.support;

import com.xinghe.cinema.movie.entity.Movie;
import com.xinghe.cinema.movie.service.MovieService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Keeps existing local demo databases aligned with the real poster catalog.
 *
 * <p>Updates happen in place so session, seat and order foreign keys remain valid.</p>
 */
@Slf4j
@Order(3)
@Component
public class DemoMovieNormalizer implements ApplicationRunner {

    private final MovieService movieService;

    @Value("${cinema.demo-data.enabled:true}")
    private boolean enabled;

    public DemoMovieNormalizer(MovieService movieService) {
        this.movieService = movieService;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!enabled) {
            return;
        }
        List<Movie> existingMovies = movieService.listAll();
        for (DemoMovieCatalog.Profile profile : DemoMovieCatalog.ALL) {
            existingMovies.stream()
                    .filter((movie) -> profile.matchesName(movie.getName()))
                    .findFirst()
                    .ifPresent((movie) -> normalize(profile, movie));
        }
    }

    private void normalize(DemoMovieCatalog.Profile profile, Movie movie) {
        if (profile.isAppliedTo(movie)) {
            return;
        }
        Movie updated = movieService.update(movie.getId(), profile.toChanges());
        log.info("演示电影资料已更新: {} -> {}", movie.getName(), updated.getName());
    }
}
