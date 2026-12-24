package com.roommates.common.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import com.roommates.common.error.InvalidRequestException;

class SortParserTest {
    private static final Map<String, String> ALANLAR = Map.of("name", "r.name", "createdAt", "r.createdAt");

    @Test
    void addsIdAsTieBreakerInTheSameDirection() {
        assertThat(sirala("name,desc")).isEqualTo("r.name DESC, r.id DESC");
        assertThat(sirala("createdAt,asc")).isEqualTo("r.createdAt ASC, r.id ASC");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = " ")
    void usesDefaultOrderWhenSortIsMissing(String sort) {
        assertThat(sirala(sort)).isEqualTo("r.createdAt DESC, r.id DESC");
    }

    @ParameterizedTest
    @ValueSource(strings = {"password,asc", "name;drop", "name,yukari", "name", "name,", ",asc",
            "name,asc,createdAt,desc", "name,asc,", "r.name,asc", "name,asc; DROP TABLE rooms"})
    void rejectsAnythingOutsideTheWhitelist(String sort) {
        assertThatThrownBy(() -> sirala(sort)).isInstanceOf(InvalidRequestException.class);
    }

    private String sirala(String sort) {
        return SortParser.toOrderBy(sort, ALANLAR, "createdAt,desc");
    }
}
