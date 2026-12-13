package com.acooldog.toolbox.route.domain.repository;

import java.nio.charset.StandardCharsets;

public final class RouteFileId {
    private RouteFileId() {
    }

    public static boolean isValid(String id) {
        if (id == null || !id.endsWith(".json") || id.indexOf('/') >= 0 || id.indexOf('\\') >= 0
                || id.getBytes(StandardCharsets.UTF_8).length > 255) {
            return false;
        }
        String stem = id.substring(0, id.length() - ".json".length());
        return !stem.equals(".") && !stem.equals("..")
                && stem.codePoints().anyMatch(c -> !Character.isWhitespace(c) && !Character.isSpaceChar(c))
                && id.codePoints().noneMatch(Character::isISOControl);
    }
}
