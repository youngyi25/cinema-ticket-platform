package com.xinghe.cinema.support;

import com.xinghe.cinema.cinema.dto.HallCreateRequest;
import com.xinghe.cinema.cinema.entity.Cinema;
import com.xinghe.cinema.cinema.entity.Hall;
import com.xinghe.cinema.cinema.service.CinemaService;
import com.xinghe.cinema.cinema.service.HallService;
import com.xinghe.cinema.common.exception.BizException;
import com.xinghe.cinema.member.entity.Coupon;
import com.xinghe.cinema.member.entity.Member;
import com.xinghe.cinema.member.service.MemberAuthService;
import com.xinghe.cinema.member.service.MemberService;
import com.xinghe.cinema.movie.entity.Movie;
import com.xinghe.cinema.movie.service.MovieService;
import com.xinghe.cinema.order.entity.RefundPolicy;
import com.xinghe.cinema.order.mapper.RefundPolicyMapper;
import com.xinghe.cinema.schedule.dto.CreateSessionRequest;
import com.xinghe.cinema.schedule.entity.PriceRule;
import com.xinghe.cinema.schedule.entity.Session;
import com.xinghe.cinema.schedule.service.PriceRuleService;
import com.xinghe.cinema.schedule.service.SessionService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 演示数据装配。
 *
 * <p>H2 是内存库，每次启动都会重建表，因此这里用服务层接口造数据 ——
 * 好处是顺带验证了「真实座位布局」「排片冲突检测」这些真实代码路径。</p>
 */
@Slf4j
@Order(2)
@Component
public class DemoDataInitializer implements ApplicationRunner {

    private static final int SESSION_CONFLICT_RETRIES = 48;
    private static final int SESSION_SHIFT_MINUTES = 5;

    private final CinemaService cinemaService;
    private final HallService hallService;
    private final MovieService movieService;
    private final PriceRuleService priceRuleService;
    private final SessionService sessionService;
    private final MemberService memberService;
    private final MemberAuthService memberAuthService;
    private final RefundPolicyMapper refundPolicyMapper;

    @Value("${cinema.demo-data.enabled:true}")
    private boolean enabled;

    @Value("${cinema.bootstrap.user-username:}")
    private String demoUsername;

    public DemoDataInitializer(CinemaService cinemaService, HallService hallService, MovieService movieService,
                               PriceRuleService priceRuleService, SessionService sessionService,
                               MemberService memberService, MemberAuthService memberAuthService,
                               RefundPolicyMapper refundPolicyMapper) {
        this.cinemaService = cinemaService;
        this.hallService = hallService;
        this.movieService = movieService;
        this.priceRuleService = priceRuleService;
        this.sessionService = sessionService;
        this.memberService = memberService;
        this.memberAuthService = memberAuthService;
        this.refundPolicyMapper = refundPolicyMapper;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!enabled) {
            return;
        }
        if (!cinemaService.listAll().isEmpty()) {
            log.info("已存在影院数据，跳过演示数据初始化");
            return;
        }

        long priceVersion = seedPriceRules();
        seedRefundPolicies();

        Cinema cinema = new Cinema();
        cinema.setName("星河影城（红谷滩店）");
        cinema.setCityCode("360100");
        cinema.setAddress("江西省南昌市红谷滩区星河路 1 号");
        cinema.setCleanupMinutes(15);
        cinemaService.create(cinema);

        Hall normal = createHall(cinema.getId(), DemoSeatLayoutCatalog.standard());
        Hall imax = createHall(cinema.getId(), DemoSeatLayoutCatalog.imax());
        Hall couple = createHall(cinema.getId(), DemoSeatLayoutCatalog.couple());

        List<Movie> movies = DemoMovieCatalog.ALL.stream()
                .map(profile -> movieService.create(profile.toMovie()))
                .toList();
        Movie m1 = movies.get(0);
        Movie m2 = movies.get(1);
        Movie m3 = movies.get(2);
        Movie m4 = movies.get(3);
        Movie m5 = movies.get(4);
        Movie m6 = movies.get(5);
        Movie m7 = movies.get(6);
        Movie m8 = movies.get(7);
        Movie m9 = movies.get(8);
        Movie m10 = movies.get(9);

        LocalDate tomorrow = LocalDate.now().plusDays(1);
        List<Session> sessions = new ArrayList<>();
        sessions.add(createSession(cinema.getId(), normal.getId(), m1.getId(), tomorrow, LocalTime.of(19, 30), "45.00", priceVersion));
        sessions.add(createSession(cinema.getId(), normal.getId(), m2.getId(), tomorrow, LocalTime.of(14, 0), "42.00", priceVersion));
        sessions.add(createSession(cinema.getId(), imax.getId(), m1.getId(), tomorrow, LocalTime.of(20, 0), "68.00", priceVersion));
        sessions.add(createSession(cinema.getId(), imax.getId(), m3.getId(), tomorrow, LocalTime.of(10, 30), "58.00", priceVersion));
        sessions.add(createSession(cinema.getId(), couple.getId(), m2.getId(), tomorrow, LocalTime.of(16, 0), "52.00", priceVersion));
        sessions.add(createSession(cinema.getId(), normal.getId(), m4.getId(), tomorrow, LocalTime.of(9, 30), "48.00", priceVersion));
        sessions.add(createSession(cinema.getId(), imax.getId(), m5.getId(), tomorrow, LocalTime.of(14, 10), "62.00", priceVersion));
        sessions.add(createSession(cinema.getId(), imax.getId(), m6.getId(), tomorrow, LocalTime.of(16, 40), "58.00", priceVersion));
        sessions.add(createSession(cinema.getId(), couple.getId(), m7.getId(), tomorrow, LocalTime.of(10, 20), "49.00", priceVersion));
        sessions.add(createSession(cinema.getId(), couple.getId(), m8.getId(), tomorrow, LocalTime.of(12, 55), "46.00", priceVersion));
        sessions.add(createSession(cinema.getId(), couple.getId(), m9.getId(), tomorrow, LocalTime.of(18, 20), "52.00", priceVersion));
        sessions.add(createSession(cinema.getId(), normal.getId(), m10.getId(), tomorrow, LocalTime.of(16, 30), "50.00", priceVersion));

        LocalDate dayAfterTomorrow = tomorrow.plusDays(1);
        sessions.add(createSession(cinema.getId(), normal.getId(), m4.getId(), dayAfterTomorrow, LocalTime.of(18, 40), "47.00", priceVersion));
        sessions.add(createSession(cinema.getId(), imax.getId(), m9.getId(), dayAfterTomorrow, LocalTime.of(19, 20), "66.00", priceVersion));
        sessions.add(createSession(cinema.getId(), couple.getId(), m5.getId(), dayAfterTomorrow, LocalTime.of(15, 30), "48.00", priceVersion));

        Member member = demoUsername == null || demoUsername.isBlank()
                ? null : memberAuthService.findByUsername(demoUsername);
        if (member == null) {
            log.warn("演示账号尚未创建，跳过优惠券初始化");
            return;
        }

        Coupon coupon = new Coupon();
        coupon.setMemberId(member.getId());
        coupon.setName("满100减20");
        coupon.setAmount(new BigDecimal("20.00"));
        coupon.setThreshold(new BigDecimal("100.00"));
        coupon.setExpireAt(LocalDateTime.now().plusDays(30));
        memberService.issueCoupon(coupon);

        Map<String, Object> info = new LinkedHashMap<>();
        info.put("cinemaId", cinema.getId());
        info.put("hallIds", List.of(normal.getId(), imax.getId(), couple.getId()));
        info.put("movieIds", movies.stream().map(Movie::getId).toList());
        info.put("sessionIds", sessions.stream().map(Session::getId).toList());
        info.put("memberId", member.getId());
        info.put("couponId", coupon.getId());
        info.put("priceVersion", priceVersion);
        log.info("演示数据初始化完成 {}", info);
        log.info("实际座位数：1号厅 {}，IMAX厅 {}，情侣厅 {}",
                normal.getActualSeatCount(), imax.getActualSeatCount(), couple.getActualSeatCount());
        log.info("快速体验：GET /session/{}/seatmap → POST /order/lock → POST /payment/{{orderNo}}/pay",
                sessions.get(0).getId());
    }

    /** 价格规则 v1：3 日型 × 4 时段 × 3 厅型 × 3 分区 = 108 条。 */
    private long seedPriceRules() {
        Map<String, BigDecimal> slotFactor = Map.of(
                "MIDNIGHT", new BigDecimal("0.80"),
                "MORNING", new BigDecimal("0.85"),
                "NOON", BigDecimal.ONE,
                "EVENING", new BigDecimal("1.20"));
        Map<Integer, BigDecimal> dayFactor = Map.of(
                1, BigDecimal.ONE,
                2, new BigDecimal("1.10"),
                3, new BigDecimal("1.20"));
        Map<Integer, BigDecimal> hallFactor = Map.of(
                1, BigDecimal.ONE,
                2, new BigDecimal("1.30"),
                3, new BigDecimal("1.50"));
        Map<String, BigDecimal> areaFactor = Map.of(
                "A", new BigDecimal("0.85"),
                "B", BigDecimal.ONE,
                "C", new BigDecimal("0.80"));

        List<PriceRule> rules = new ArrayList<>();
        for (Map.Entry<Integer, BigDecimal> day : dayFactor.entrySet()) {
            for (Map.Entry<String, BigDecimal> slot : slotFactor.entrySet()) {
                for (Map.Entry<Integer, BigDecimal> hall : hallFactor.entrySet()) {
                    for (Map.Entry<String, BigDecimal> area : areaFactor.entrySet()) {
                        PriceRule rule = new PriceRule();
                        rule.setDayType(day.getKey());
                        rule.setTimeSlot(slot.getKey());
                        rule.setHallType(hall.getKey());
                        rule.setAreaCode(area.getKey());
                        rule.setMultiplier(day.getValue()
                                .multiply(slot.getValue())
                                .multiply(hall.getValue())
                                .multiply(area.getValue())
                                .setScale(4, RoundingMode.HALF_UP));
                        rules.add(rule);
                    }
                }
            }
        }
        return priceRuleService.createVersion(rules);
    }

    /** 退票阶梯（文档 6.1）：>24h 免费、2~24h 10%、0~2h 30%。 */
    private void seedRefundPolicies() {
        insertPolicy(24, "0.0000");
        insertPolicy(2, "0.1000");
        insertPolicy(0, "0.3000");
    }

    private void insertPolicy(int hoursBefore, String rate) {
        RefundPolicy p = new RefundPolicy();
        p.setCinemaId(null);
        p.setHoursBefore(hoursBefore);
        p.setFeeRate(new BigDecimal(rate));
        p.setEnabled(1);
        refundPolicyMapper.insert(p);
    }

    private Hall createHall(Long cinemaId, DemoSeatLayoutCatalog.Profile profile) {
        HallCreateRequest req = new HallCreateRequest();
        req.setCinemaId(cinemaId);
        req.setName(profile.hallName());
        req.setHallType(profile.hallType());
        req.setRowCount(profile.rowCount());
        req.setColCount(profile.colCount());
        switch (profile.hallType()) {
            case 2 -> {
                req.setScreenWidthMeters(new BigDecimal("12.00"));
                req.setScreenHeightMeters(new BigDecimal("6.00"));
            }
            case 3 -> {
                req.setScreenWidthMeters(new BigDecimal("24.00"));
                req.setScreenHeightMeters(new BigDecimal("12.00"));
            }
            default -> {
                req.setScreenWidthMeters(new BigDecimal("16.00"));
                req.setScreenHeightMeters(new BigDecimal("7.00"));
            }
        }
        req.setLayout(profile.layout());
        return hallService.createHall(req);
    }

    private Session createSession(Long cinemaId, Long hallId, Long movieId, LocalDate date,
                                  LocalTime time, String basePrice, long priceVersion) {
        LocalTime candidateTime = time;
        for (int attempt = 0; attempt <= SESSION_CONFLICT_RETRIES; attempt++) {
            CreateSessionRequest req = new CreateSessionRequest();
            req.setCinemaId(cinemaId);
            req.setHallId(hallId);
            req.setMovieId(movieId);
            req.setStartTime(LocalDateTime.of(date, candidateTime));
            req.setBasePrice(new BigDecimal(basePrice));
            req.setPriceVersion(priceVersion);
            try {
                return sessionService.create(req);
            } catch (BizException ex) {
                if (!ex.getMessage().contains("场次时间冲突") || attempt == SESSION_CONFLICT_RETRIES) {
                    throw ex;
                }
                LocalTime next = candidateTime.plusMinutes(SESSION_SHIFT_MINUTES);
                log.info("演示场次 {} {} 发生冲突，顺延至 {}", movieId, candidateTime, next);
                candidateTime = next;
            }
        }
        throw new IllegalStateException("演示场次无法找到可用时间");
    }
}
