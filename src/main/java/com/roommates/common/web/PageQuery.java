package com.roommates.common.web;

import com.roommates.common.error.InvalidRequestException;

/** Liste uçlarının sayfa isteği. {@code sort} ham haliyle taşınır; {@link SortParser} denetler. */
public record PageQuery(int page, int size, String sort) {
    public static final String DEFAULT_PAGE = "0";
    public static final String DEFAULT_SIZE = "20";
    public static final int MAX_SIZE = 100;

    public PageQuery {
        if (page < 0) {
            throw new InvalidRequestException("page 0 veya daha büyük olmalı");
        }
        if (size < 1 || size > MAX_SIZE) {
            throw new InvalidRequestException("size 1 ile " + MAX_SIZE + " arasında olmalı");
        }
        // JPA ilk kaydın sırasını int alır; taşan çarpım negatif sayıya dönüp 500 üretirdi.
        if ((long) page * size > Integer.MAX_VALUE) {
            throw new InvalidRequestException("page çok büyük");
        }
    }

    /** Sayfanın ilk kaydının sıfırdan başlayan sırası. */
    public int offset() {
        return page * size;
    }
}
