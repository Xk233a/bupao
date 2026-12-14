package com.acooldog.toolbox.route.domain.usecase;

import com.acooldog.toolbox.route.domain.model.RouteDefinition;
import com.acooldog.toolbox.route.domain.repository.RouteRepository;

import java.io.IOException;
import java.util.List;

public final class GetRoutesUseCase {
    private final RouteRepository routeRepository;

    public GetRoutesUseCase(RouteRepository routeRepository) {
        this.routeRepository = routeRepository;
    }

    public RouteDefinition get(String id) throws IOException { return routeRepository.getRoute(id); }

    public List<RouteDefinition> scan(List<String> skipped) throws IOException {
        return routeRepository.scanRoutes(skipped);
    }

    public List<RouteDefinition> execute() throws IOException {
        return routeRepository.getRoutes();
    }
}
