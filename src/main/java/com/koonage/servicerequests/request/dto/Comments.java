package com.koonage.servicerequests.request.dto;

final class Comments {

    private Comments() {
    }

    /** Trims a comment and treats a blank one as absent. */
    static String normalize(String comment) {
        if (comment == null) {
            return null;
        }
        String stripped = comment.strip();
        return stripped.isEmpty() ? null : stripped;
    }
}
