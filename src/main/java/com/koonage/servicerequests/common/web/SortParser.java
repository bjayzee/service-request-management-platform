package com.koonage.servicerequests.common.web;

import java.util.Locale;
import java.util.Map;

import org.springframework.data.domain.Sort;

import com.koonage.servicerequests.common.error.BadRequestException;

/**
 * Parses a {@code field,direction} sort parameter against an allow-list mapping public field names to entity
 * properties. Client input is never passed through to the query unchecked.
 */
public final class SortParser {

    private SortParser() {
    }

    public static Sort parse(String value, Map<String, String> allowedFields, String tieBreakerProperty) {
        String[] parts = value.split(",", -1);
        if (parts.length > 2 || parts[0].isBlank()) {
            throw invalid(allowedFields);
        }
        String property = allowedFields.get(parts[0].strip());
        if (property == null) {
            throw invalid(allowedFields);
        }
        Sort.Direction direction = Sort.Direction.ASC;
        if (parts.length == 2) {
            direction = switch (parts[1].strip().toLowerCase(Locale.ROOT)) {
                case "asc" -> Sort.Direction.ASC;
                case "desc" -> Sort.Direction.DESC;
                default -> throw invalid(allowedFields);
            };
        }
        Sort sort = Sort.by(direction, property);
        return property.equals(tieBreakerProperty) ? sort : sort.and(Sort.by(direction, tieBreakerProperty));
    }

    private static BadRequestException invalid(Map<String, String> allowedFields) {
        return new BadRequestException("sort",
                "must be '<field>' or '<field>,asc|desc' where field is one of " + allowedFields.keySet());
    }
}
