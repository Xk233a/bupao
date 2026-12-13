package com.acooldog.toolbox.backup.data;

import com.acooldog.toolbox.backup.domain.RouteTextStore;
import com.acooldog.toolbox.route.data.FileRouteRepository;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * Adapter exposing the single legal route repository as raw text for the backup
 * feature. Every write still goes through FileRouteRepository.
 */
public final class RepositoryRouteTextStore implements RouteTextStore {
    private final FileRouteRepository repository;

    public RepositoryRouteTextStore(FileRouteRepository repository) {
        this.repository = repository;
    }

    @Override
    public List<String> listRouteIds() throws IOException {
        return repository.listRouteIds();
    }

    @Override
    public void validateRouteText(String routeId, String content) throws IOException {
        repository.validateRouteText(routeId, content);
    }

    @Override
    public Map<String, String> readAllRouteTexts() throws IOException {
        return repository.readAllRouteTexts();
    }

    @Override
    public void writeRouteText(String routeId, String content) throws IOException {
        repository.writeRouteText(routeId, content);
    }
}
