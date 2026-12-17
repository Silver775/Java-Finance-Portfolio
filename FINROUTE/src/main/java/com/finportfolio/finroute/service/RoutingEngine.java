package com.finportfolio.finroute.service;

import com.finportfolio.finroute.model.CurrencyTotal;
import com.finportfolio.finroute.model.Instruction;
import com.finportfolio.finroute.model.InstructionBatch;
import com.finportfolio.finroute.model.Rail;
import com.finportfolio.finroute.model.RailCatalog;
import com.finportfolio.finroute.model.RailUsage;
import com.finportfolio.finroute.model.RejectReason;
import com.finportfolio.finroute.model.RejectedInstruction;
import com.finportfolio.finroute.model.RouteDecision;
import com.finportfolio.finroute.model.RoutingReport;
import com.finportfolio.finroute.model.RoutingSummary;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Deterministic routing engine.
 *
 * <p>Valid instructions are processed by ascending priority and then ascending
 * instruction id. Each instruction picks the eligible rail with the lowest fee;
 * ties are broken by lower settlement time and then by rail id. Rails with a
 * positive daily capacity consume capacity as instructions are routed.
 */
public final class RoutingEngine {

    private static final Comparator<Instruction> PROCESSING_ORDER =
            Comparator.comparingInt(Instruction::priority).thenComparing(Instruction::instructionId);

    public RoutingReport route(RailCatalog catalog, InstructionBatch batch) {
        List<Rail> rails = catalog.rails();
        Map<String, Long> remainingCapacity = new LinkedHashMap<>();
        for (Rail rail : rails) {
            if (rail.dailyCapacityMinor() > 0) {
                remainingCapacity.put(rail.id(), rail.dailyCapacityMinor());
            }
        }

        List<Instruction> ordered = new ArrayList<>(batch.valid());
        ordered.sort(PROCESSING_ORDER);

        List<RouteDecision> routes = new ArrayList<>();
        List<RejectedInstruction> rejects = new ArrayList<>(batch.rejected());
        Map<String, Rail> railsById = new HashMap<>();
        Map<String, int[]> railCounts = new HashMap<>();
        Map<String, long[]> railTotals = new HashMap<>();
        for (Rail rail : rails) {
            railsById.put(rail.id(), rail);
        }

        for (Instruction instruction : ordered) {
            Rail selected = null;
            long selectedFee = 0;
            for (Rail rail : rails) {
                if (!isEligible(rail, instruction, remainingCapacity)) {
                    continue;
                }
                long fee = FeeCalculator.calculate(rail, instruction.amountMinor());
                if (selected == null || isBetter(rail, fee, selected, selectedFee)) {
                    selected = rail;
                    selectedFee = fee;
                }
            }
            if (selected == null) {
                rejects.add(new RejectedInstruction(
                        instruction.line(), instruction.instructionId(), RejectReason.NO_ELIGIBLE_RAIL));
                continue;
            }
            routes.add(new RouteDecision(instruction, selected, selectedFee));
            if (remainingCapacity.containsKey(selected.id())) {
                remainingCapacity.put(selected.id(),
                        remainingCapacity.get(selected.id()) - instruction.amountMinor());
            }
            railCounts.computeIfAbsent(selected.id(), key -> new int[1])[0]++;
            long[] totals = railTotals.computeIfAbsent(selected.id(), key -> new long[2]);
            totals[0] += instruction.amountMinor();
            totals[1] += selectedFee;
        }

        rejects.sort(Comparator.comparingInt(RejectedInstruction::line));
        List<RailUsage> railUsage = buildRailUsage(railsById, railCounts, railTotals, remainingCapacity);
        RoutingSummary summary = buildSummary(routes, rejects);
        return new RoutingReport(routes, rejects, railUsage, summary);
    }

    private static boolean isEligible(Rail rail, Instruction instruction, Map<String, Long> remainingCapacity) {
        if (!rail.active() || !rail.currency().equals(instruction.currency())) {
            return false;
        }
        long amount = instruction.amountMinor();
        if (amount < rail.minAmountMinor() || amount > rail.maxAmountMinor()) {
            return false;
        }
        if (rail.dailyCapacityMinor() <= 0) {
            return true;
        }
        return remainingCapacity.get(rail.id()) >= amount;
    }

    private static boolean isBetter(Rail candidate, long candidateFee, Rail current, long currentFee) {
        if (candidateFee != currentFee) {
            return candidateFee < currentFee;
        }
        if (candidate.settlementMinutes() != current.settlementMinutes()) {
            return candidate.settlementMinutes() < current.settlementMinutes();
        }
        return candidate.id().compareTo(current.id()) < 0;
    }

    private static List<RailUsage> buildRailUsage(Map<String, Rail> railsById, Map<String, int[]> railCounts,
            Map<String, long[]> railTotals, Map<String, Long> remainingCapacity) {
        List<RailUsage> usage = new ArrayList<>();
        for (String railId : railCounts.keySet().stream().sorted().toList()) {
            Rail rail = railsById.get(railId);
            long[] totals = railTotals.get(railId);
            Long remaining = rail.dailyCapacityMinor() > 0 ? remainingCapacity.get(railId) : null;
            usage.add(new RailUsage(railId, rail.name(), rail.currency(), railCounts.get(railId)[0],
                    totals[0], totals[1], remaining));
        }
        return usage;
    }

    private static RoutingSummary buildSummary(List<RouteDecision> routes, List<RejectedInstruction> rejects) {
        Map<String, int[]> counts = new TreeMap<>();
        Map<String, long[]> totals = new TreeMap<>();
        for (RouteDecision route : routes) {
            String currency = route.instruction().currency();
            counts.computeIfAbsent(currency, key -> new int[1])[0]++;
            long[] currencyTotals = totals.computeIfAbsent(currency, key -> new long[2]);
            currencyTotals[0] += route.instruction().amountMinor();
            currencyTotals[1] += route.feeMinor();
        }
        List<CurrencyTotal> byCurrency = new ArrayList<>();
        for (Map.Entry<String, int[]> entry : counts.entrySet()) {
            long[] currencyTotals = totals.get(entry.getKey());
            byCurrency.add(new CurrencyTotal(entry.getKey(), entry.getValue()[0],
                    currencyTotals[0], currencyTotals[1]));
        }
        return new RoutingSummary(routes.size(), rejects.size(), byCurrency);
    }
}
