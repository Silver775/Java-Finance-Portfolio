package com.finportfolio.finroute.model;

import java.util.List;

/**
 * Complete routing report. Routes keep processing order, rejects are sorted by
 * CSV line and rail usage is sorted by rail id.
 */
public record RoutingReport(
        List<RouteDecision> routes,
        List<RejectedInstruction> rejects,
        List<RailUsage> railUsage,
        RoutingSummary summary) {

    public RoutingReport {
        routes = List.copyOf(routes);
        rejects = List.copyOf(rejects);
        railUsage = List.copyOf(railUsage);
    }
}
