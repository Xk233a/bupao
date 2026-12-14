package com.acooldog.toolbox.backup.domain;

import java.io.IOException;
import java.util.List;


/**
 * Raw-text access to the route file store. Implementations must route every write
 * through the single legal route repository so atomicity, size and path rules hold.
 */
public interface RouteTextStore {
    List<String> listRouteIds() throws IOException;

    String readRouteText(String id) throws IOException;

    default Object lock() { return this; }
    void begin(List<String> ids, String settings) throws IOException;
    void commit() throws IOException;
    void recover(SettingsRestore restore) throws IOException;

    interface SettingsRestore { void apply(String text) throws IOException; }

    void validateRouteText(String routeId, String content) throws IOException;

    void writeRouteText(String routeId, String content) throws IOException;
}
