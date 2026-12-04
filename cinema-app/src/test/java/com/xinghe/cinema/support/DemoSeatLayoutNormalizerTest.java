package com.xinghe.cinema.support;

import com.xinghe.cinema.cinema.entity.Hall;
import com.xinghe.cinema.cinema.mapper.HallMapper;
import com.xinghe.cinema.cinema.service.HallService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.stream.IntStream;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DemoSeatLayoutNormalizerTest {

    @Test
    void synchronizesEachCuratedHallLayout() {
        HallMapper hallMapper = mock(HallMapper.class);
        HallService hallService = mock(HallService.class);
        DemoSeatLayoutNormalizer normalizer = new DemoSeatLayoutNormalizer(hallMapper, hallService);
        ReflectionTestUtils.setField(normalizer, "enabled", true);

        List<Hall> halls = IntStream.range(0, DemoSeatLayoutCatalog.all().size())
                .mapToObj(index -> hall((long) index + 1, DemoSeatLayoutCatalog.all().get(index)))
                .toList();
        when(hallMapper.selectList(null)).thenReturn(halls);
        when(hallService.listSeats(anyLong())).thenReturn(List.of());

        normalizer.run(null);

        for (int index = 0; index < DemoSeatLayoutCatalog.all().size(); index++) {
            DemoSeatLayoutCatalog.Profile profile = DemoSeatLayoutCatalog.all().get(index);
            verify(hallService).synchronizeSeatLayout(eq((long) index + 1), eq(profile.layout()));
        }
    }

    private Hall hall(long id, DemoSeatLayoutCatalog.Profile profile) {
        Hall hall = new Hall();
        hall.setId(id);
        hall.setName(profile.hallName());
        hall.setHallType(profile.hallType());
        return hall;
    }
}
