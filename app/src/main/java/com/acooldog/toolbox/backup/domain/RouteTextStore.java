package com.acooldog.toolbox.backup.domain;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * Raw-text access to the route file store. Implementations must route every write
 * through the single legal route repository so atomicity, size and path rules hold.
 */
public interface RouteTextStore {
    List<String> listRouteIds() throws IOException;

    Map<String, String> readAllRouteTexts() throws IOException;

    void validateRouteText(String routeId, String content) throws IOException;

    void writeRouteText(String routeId, String content) throws IOException;
}
