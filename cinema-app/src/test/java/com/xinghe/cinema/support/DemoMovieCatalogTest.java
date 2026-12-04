package com.xinghe.cinema.support;

import com.xinghe.cinema.movie.entity.Movie;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DemoMovieCatalogTest {

    @Test
    void buildsCompleteRealMovieProfiles() {
        Movie movie = DemoMovieCatalog.WANDERING_EARTH_2.toMovie();

        assertEquals("流浪地球2", movie.getName());
        assertEquals(173, movie.getDurationMinutes());
        assertEquals(0, new BigDecimal("8.3").compareTo(movie.getRating()));
        assertEquals(LocalDate.of(2023, 1, 22), movie.getReleaseDate());
        assertEquals("/assets/posters/wandering-earth-2.jpg", movie.getPosterUrl());
        assertTrue(movie.getActors().contains("刘德华"));
    }

    @Test
    void recognizesLegacyNamesForInPlaceMigration() {
        assertTrue(DemoMovieCatalog.WANDERING_EARTH_2.matchesName(" 流浪地球3 "));
        assertTrue(DemoMovieCatalog.LOST_IN_THE_STARS.matchesName("深海回响"));
        assertTrue(DemoMovieCatalog.CHANGAN.matchesName("长安十二时辰"));
        assertFalse(DemoMovieCatalog.CHANGAN.matchesName("流浪地球2"));
    }

    @Test
    void detectsWhetherCurrentDatabaseRowIsAlreadyNormalized() {
        Movie movie = DemoMovieCatalog.CHANGAN.toMovie();
        movie.setStatus(1);

        assertTrue(DemoMovieCatalog.CHANGAN.isAppliedTo(movie));
        movie.setPosterUrl("/assets/poster-city.svg");
        assertFalse(DemoMovieCatalog.CHANGAN.isAppliedTo(movie));
    }

    @Test
    void catalogProvidesAtLeastTenUniqueMoviesWithBundledPosters() {
        List<DemoMovieCatalog.Profile> profiles = DemoMovieCatalog.ALL;

        assertTrue(profiles.size() >= 10);
        assertEquals(profiles.size(), new HashSet<>(profiles.stream().map(DemoMovieCatalog.Profile::name).toList()).size());
        for (DemoMovieCatalog.Profile profile : profiles) {
            assertTrue(profile.posterUrl().startsWith("/assets/posters/"));
            assertNotNull(getClass().getResource("/static" + profile.posterUrl()), profile.name() + " 海报文件不存在");
        }
    }
}
