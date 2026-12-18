package com.koonage.servicerequests.common.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.domain.Sort;

import com.koonage.servicerequests.common.error.BadRequestException;

class SortParserTest {

    private static final Map<String, String> ALLOWED = Map.of("createdAt", "createdAt", "title", "title");

    @Test
    void parsesFieldAndDirectionAndAddsTieBreaker() {
        Sort sort = SortParser.parse("createdAt,desc", ALLOWED, "id");
        assertThat(sort.getOrderFor("createdAt").getDirection()).isEqualTo(Sort.Direction.DESC);
        assertThat(sort.getOrderFor("id").getDirection()).isEqualTo(Sort.Direction.DESC);
        assertThat(SortParser.parse("title", ALLOWED, "id").getOrderFor("title").isAscending()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"password", "createdAt,sideways", "", ",desc", "title,asc,extra", "createdAt; drop table"})
    void rejectsAnythingOutsideTheAllowList(String value) {
        assertThatThrownBy(() -> SortParser.parse(value, ALLOWED, "id")).isInstanceOf(BadRequestException.class);
    }
}
