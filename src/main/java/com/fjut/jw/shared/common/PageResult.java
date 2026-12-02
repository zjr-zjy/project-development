package com.fjut.jw.shared.common;

import org.springframework.data.domain.Page;

import java.util.List;

/**
 * 统一分页返回:{ items, total, page, size }。
 * page 从 1 开始,size 默认 10、最大 100(见 LA-01 接口规范)。
 */
public record PageResult<T>(List<T> items, long total, int page, int size) {

    public static <T> PageResult<T> of(Page<T> page) {
        return new PageResult<>(page.getContent(), page.getTotalElements(),
                page.getNumber() + 1, page.getSize());
    }

    public static <T> PageResult<T> of(List<T> items, long total, int page, int size) {
        return new PageResult<>(items, total, page, size);
    }
}
