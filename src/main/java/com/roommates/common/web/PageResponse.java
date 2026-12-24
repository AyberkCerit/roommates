package com.roommates.common.web;

import java.util.List;

public record PageResponse<T>(
        List<T> content,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
    public static <T> PageResponse<T> of(List<T> icerik, PageQuery sayfa, long toplam) {
        int sayfaSayisi = (int) ((toplam + sayfa.size() - 1) / sayfa.size());
        return new PageResponse<>(icerik, sayfa.page(), sayfa.size(), toplam, sayfaSayisi);
    }
}
