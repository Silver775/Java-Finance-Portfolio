package com.finportfolio.finroute.report;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.util.DefaultIndenter;
import com.fasterxml.jackson.core.util.DefaultPrettyPrinter;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.finportfolio.finroute.error.FinRouteException;
import com.finportfolio.finroute.model.CurrencyTotal;
import com.finportfolio.finroute.model.RailUsage;
import com.finportfolio.finroute.model.RejectedInstruction;
import com.finportfolio.finroute.model.RouteDecision;
import com.finportfolio.finroute.model.RoutingReport;
import com.finportfolio.finroute.report.JsonReportModel.JsonCurrencyTotal;
import com.finportfolio.finroute.report.JsonReportModel.JsonRailUsage;
import com.finportfolio.finroute.report.JsonReportModel.JsonReject;
import com.finportfolio.finroute.report.JsonReportModel.JsonReport;
import com.finportfolio.finroute.report.JsonReportModel.JsonRoute;
import com.finportfolio.finroute.report.JsonReportModel.JsonSummary;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Renders a routing report as deterministic pretty-printed JSON with LF line endings. */
public final class JsonReportFormatter {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    public String format(RoutingReport report) {
        JsonReport model = toModel(report);
        DefaultPrettyPrinter printer = new DefaultPrettyPrinter();
        DefaultIndenter indenter = new DefaultIndenter("  ", "\n");
        printer.indentObjectsWith(indenter);
        printer.indentArraysWith(indenter);
        try {
            return MAPPER.writer(printer).writeValueAsString(model) + "\n";
        } catch (JsonProcessingException ex) {
            throw new FinRouteException("cannot render JSON report", ex);
        }
    }

    private static JsonReport toModel(RoutingReport report) {
        List<JsonRoute> routes = new ArrayList<>();
        for (RouteDecision route : report.routes()) {
            routes.add(new JsonRoute(
                    route.instruction().line(),
                    route.instruction().instructionId(),
                    route.instruction().clientId(),
                    route.instruction().currency(),
                    route.instruction().amountMinor(),
                    route.instruction().priority(),
                    route.rail().id(),
                    route.feeMinor(),
                    route.rail().settlementMinutes()));
        }
        List<JsonReject> rejects = new ArrayList<>();
        for (RejectedInstruction reject : report.rejects()) {
            rejects.add(new JsonReject(reject.line(), reject.instructionId(), reject.reason().name()));
        }
        List<JsonRailUsage> railUsage = new ArrayList<>();
        for (RailUsage usage : report.railUsage()) {
            railUsage.add(new JsonRailUsage(usage.railId(), usage.currency(), usage.routedCount(),
                    usage.amountMinor(), usage.feeMinor(), usage.remainingCapacityMinor()));
        }
        Map<String, JsonCurrencyTotal> totals = new LinkedHashMap<>();
        for (CurrencyTotal total : report.summary().totalsByCurrency()) {
            totals.put(total.currency(), new JsonCurrencyTotal(
                    total.routedCount(), total.amountMinor(), total.feeMinor()));
        }
        JsonSummary summary = new JsonSummary(
                report.summary().routedCount(), report.summary().rejectedCount(), totals);
        return new JsonReport(routes, rejects, railUsage, summary);
    }
}
