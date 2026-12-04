package com.xinghe.cinema.order.dto;

import lombok.Data;

import java.util.List;

@Data
public class PageResult<T> {

    private List<T> items;
    private long total;
    private int page;
    private int size;
    private boolean hasNext;

    public static <T> PageResult<T> of(List<T> items, long total, int page, int size) {
        PageResult<T> result = new PageResult<>();
        result.setItems(items);
        result.setTotal(total);
        result.setPage(page);
        result.setSize(size);
        result.setHasNext((long) page * size < total);
        return result;
    }
}
