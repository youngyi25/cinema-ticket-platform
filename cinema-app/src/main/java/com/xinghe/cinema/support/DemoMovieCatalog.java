package com.xinghe.cinema.support;

import com.xinghe.cinema.movie.entity.Movie;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * Demo movie metadata shared by the initializer and the MySQL normalizer.
 */
public final class DemoMovieCatalog {

    public static final Profile WANDERING_EARTH_2 = new Profile(
            "流浪地球2",
            List.of("流浪地球3"),
            173,
            "郭帆",
            "吴京、刘德华、李雪健、沙溢、宁理",
            "科幻 / 冒险 / 灾难",
            "8.3",
            LocalDate.of(2023, 1, 22),
            "/assets/posters/wandering-earth-2.jpg",
            "太阳危机即将来袭，人类计划在地球表面建造巨大的推进器寻找新的家园。"
    );

    public static final Profile LOST_IN_THE_STARS = new Profile(
            "消失的她",
            List.of("深海回响"),
            121,
            "崔睿、刘翔",
            "朱一龙、倪妮、文咏珊、杜江",
            "悬疑 / 犯罪 / 剧情",
            "6.6",
            LocalDate.of(2023, 6, 22),
            "/assets/posters/lost-in-the-stars.jpg",
            "何非的妻子在海外旅行中离奇消失，一位陌生女子却突然出现并自称是他的妻子。"
    );

    public static final Profile CHANGAN = new Profile(
            "长安三万里",
            List.of("长安十二时辰"),
            168,
            "谢君伟、邹靖",
            "杨天翔、凌振赫、吴俊全",
            "动画 / 历史 / 剧情",
            "8.3",
            LocalDate.of(2023, 7, 8),
            "/assets/posters/changan.jpg",
            "安史之乱后，高适回望与李白的一生交游，也回望大唐由盛转衰的时代风云。"
    );

    public static final Profile NE_ZHA_2 = new Profile(
            "哪吒之魔童闹海",
            List.of("哪吒2"),
            144,
            "饺子",
            "吕艳婷、囧森瑟夫、瀚墨、陈浩",
            "动画 / 奇幻 / 喜剧",
            "8.5",
            LocalDate.of(2025, 1, 29),
            "/assets/posters/ne-zha-2.jpg",
            "天劫之后，哪吒与敖丙的灵魂得以保住，太乙真人以七色宝莲重塑二人的肉身，新的考验也随之而来。"
    );

    public static final Profile YOLO = new Profile(
            "热辣滚烫",
            List.of(),
            129,
            "贾玲",
            "贾玲、雷佳音、张小斐、赵海燕",
            "剧情 / 喜剧 / 运动",
            "7.5",
            LocalDate.of(2024, 2, 10),
            "/assets/posters/yolo.jpg",
            "乐莹在经历生活低谷后接触拳击，在一次次训练与选择中重新找回自己的力量和人生方向。"
    );

    public static final Profile PEGASUS_2 = new Profile(
            "飞驰人生2",
            List.of(),
            121,
            "韩寒",
            "沈腾、范丞丞、尹正、张本煜",
            "喜剧 / 运动",
            "7.6",
            LocalDate.of(2024, 2, 10),
            "/assets/posters/pegasus-2.jpg",
            "昔日冠军张驰成为驾校教练，在意外获得组建车队的机会后，再次向巴音布鲁克拉力赛发起挑战。"
    );

    public static final Profile ARTICLE_20 = new Profile(
            "第二十条",
            List.of(),
            141,
            "张艺谋",
            "雷佳音、马丽、赵丽颖、高叶",
            "剧情 / 喜剧 / 家庭",
            "7.5",
            LocalDate.of(2024, 2, 10),
            "/assets/posters/article-20.jpg",
            "挂职检察官韩明在处理一桩分歧巨大的案件时，对情与法、公平与正义有了新的理解。"
    );

    public static final Profile SUCCESSOR = new Profile(
            "抓娃娃",
            List.of(),
            133,
            "闫非、彭大魔",
            "沈腾、马丽、史彭元、萨日娜",
            "喜剧 / 家庭",
            "7.3",
            LocalDate.of(2024, 7, 16),
            "/assets/posters/successor.jpg",
            "马成钢与春兰为了让小儿子体验真实生活，精心设计了一场覆盖日常方方面面的成长计划。"
    );

    public static final Profile HER_STORY = new Profile(
            "好东西",
            List.of(),
            123,
            "邵艺辉",
            "宋佳、钟楚曦、曾慕梅、章宇",
            "剧情 / 喜剧 / 女性",
            "8.8",
            LocalDate.of(2024, 11, 22),
            "/assets/posters/her-story.jpg",
            "正直勇敢的单亲妈妈王铁梅与邻居小叶相遇，在轻松而真诚的日常相处中重新理解生活与自我。"
    );

    public static final Profile THE_PIG_SNAKE_PIGEON = new Profile(
            "周处除三害",
            List.of(),
            134,
            "黄精甫",
            "阮经天、袁富华、陈以文、王净",
            "动作 / 犯罪 / 剧情",
            "8.1",
            LocalDate.of(2024, 3, 1),
            "/assets/posters/the-pig-snake-pigeon.jpg",
            "通缉犯陈桂林在得知自己命不久矣后，决定追查并除掉排名更前的两名罪犯，以留下自己的名字。"
    );

    public static final List<Profile> ALL = List.of(
            WANDERING_EARTH_2,
            LOST_IN_THE_STARS,
            CHANGAN,
            NE_ZHA_2,
            YOLO,
            PEGASUS_2,
            ARTICLE_20,
            SUCCESSOR,
            HER_STORY,
            THE_PIG_SNAKE_PIGEON
    );

    private DemoMovieCatalog() {
    }

    public record Profile(
            String name,
            List<String> aliases,
            int durationMinutes,
            String director,
            String actors,
            String genre,
            String rating,
            LocalDate releaseDate,
            String posterUrl,
            String synopsis
    ) {

        public Profile {
            aliases = List.copyOf(aliases);
        }

        public boolean matchesName(String candidate) {
            String normalized = normalize(candidate);
            if (normalized == null) {
                return false;
            }
            return name.equals(normalized) || aliases.contains(normalized);
        }

        public Movie toMovie() {
            Movie movie = new Movie();
            applyTo(movie);
            return movie;
        }

        public Movie toChanges() {
            return toMovie();
        }

        public boolean isAppliedTo(Movie movie) {
            if (movie == null) {
                return false;
            }
            return name.equals(normalize(movie.getName()))
                    && Objects.equals(durationMinutes, movie.getDurationMinutes())
                    && Objects.equals(director, movie.getDirector())
                    && Objects.equals(actors, movie.getActors())
                    && Objects.equals(genre, movie.getGenre())
                    && Objects.equals("汉语普通话", movie.getLanguage())
                    && Objects.equals("中国大陆", movie.getCountry())
                    && sameRating(movie.getRating())
                    && Objects.equals(releaseDate, movie.getReleaseDate())
                    && Objects.equals(posterUrl, movie.getPosterUrl())
                    && Objects.equals(synopsis, movie.getSynopsis());
        }

        private void applyTo(Movie movie) {
            movie.setName(name);
            movie.setDurationMinutes(durationMinutes);
            movie.setDirector(director);
            movie.setActors(actors);
            movie.setGenre(genre);
            movie.setLanguage("汉语普通话");
            movie.setCountry("中国大陆");
            movie.setRating(new BigDecimal(rating));
            movie.setReleaseDate(releaseDate);
            movie.setPosterUrl(posterUrl);
            movie.setSynopsis(synopsis);
        }

        private boolean sameRating(BigDecimal actual) {
            return actual != null && actual.compareTo(new BigDecimal(rating)) == 0;
        }

        private static String normalize(String value) {
            if (value == null) {
                return null;
            }
            String normalized = value.trim();
            return normalized.isEmpty() ? null : normalized;
        }
    }
}
