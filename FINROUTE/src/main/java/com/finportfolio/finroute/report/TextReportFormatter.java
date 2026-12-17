package com.finportfolio.finroute.report;

import com.finportfolio.finroute.model.CurrencyTotal;
import com.finportfolio.finroute.model.Money;
import com.finportfolio.finroute.model.RailUsage;
import com.finportfolio.finroute.model.RejectedInstruction;
import com.finportfolio.finroute.model.RouteDecision;
import com.finportfolio.finroute.model.RoutingReport;
import java.util.Locale;

/** Renders a routing report as fixed-column plain text with {@code \n} line endings. */
public final class TextReportFormatter {

    private static final String NL = "\n";

    public String format(RoutingReport report) {
        StringBuilder sb = new StringBuilder();
        sb.append("FINROUTE routing report").append(NL);
        sb.append("=======================").append(NL);

        sb.append(String.format(Locale.ROOT, "Routed payments (%d):%s", report.routes().size(), NL));
        if (report.routes().isEmpty()) {
            sb.append("  (none)").append(NL);
        } else {
            sb.append(String.format(Locale.ROOT, "%-3s %-4s %-17s %-12s %-8s %-11s %-12s %-9s %s%s",
                    "#", "Line", "Instruction", "Client", "Currency", "Amount", "Rail", "Fee",
                    "Settlement", NL));
            int index = 1;
            for (RouteDecision route : report.routes()) {
                sb.append(String.format(Locale.ROOT, "%-3d %-4d %-17s %-12s %-8s %-11s %-12s %-9s %d min%s",
                        index,
                        route.instruction().line(),
                        route.instruction().instructionId(),
                        route.instruction().clientId(),
                        route.instruction().currency(),
                        Money.format(route.instruction().amountMinor()),
                        route.rail().id(),
                        Money.format(route.feeMinor()),
                        route.rail().settlementMinutes(),
                        NL));
                index++;
            }
        }

        sb.append(String.format(Locale.ROOT, "Rejected instructions (%d):%s", report.rejects().size(), NL));
        if (report.rejects().isEmpty()) {
            sb.append("  (none)").append(NL);
        } else {
            sb.append(String.format(Locale.ROOT, "%-4s %-17s %s%s", "Line", "Instruction", "Reason", NL));
            for (RejectedInstruction reject : report.rejects()) {
                sb.append(String.format(Locale.ROOT, "%-4d %-17s %s%s",
                        reject.line(), reject.instructionId(), reject.reason().name(), NL));
            }
        }

        sb.append(String.format(Locale.ROOT, "Rail usage (%d):%s", report.railUsage().size(), NL));
        if (report.railUsage().isEmpty()) {
            sb.append("  (none)").append(NL);
        } else {
            sb.append(String.format(Locale.ROOT, "%-12s %-8s %-6s %-11s %-10s %s%s",
                    "Rail", "Currency", "Routed", "Amount", "Fees", "Remaining capacity", NL));
            for (RailUsage usage : report.railUsage()) {
                String remaining = usage.remainingCapacityMinor() == null
                        ? "unlimited"
                        : Money.format(usage.remainingCapacityMinor());
                sb.append(String.format(Locale.ROOT, "%-12s %-8s %-6d %-11s %-10s %s%s",
                        usage.railId(),
                        usage.currency(),
                        usage.routedCount(),
                        Money.format(usage.amountMinor()),
                        Money.format(usage.feeMinor()),
                        remaining,
                        NL));
            }
        }

        sb.append("Totals by currency:").append(NL);
        if (report.summary().totalsByCurrency().isEmpty()) {
            sb.append("  (none)").append(NL);
        } else {
            for (CurrencyTotal total : report.summary().totalsByCurrency()) {
                sb.append(String.format(Locale.ROOT, "%-3s routed=%d amount=%s fees=%s%s",
                        total.currency(),
                        total.routedCount(),
                        Money.format(total.amountMinor()),
                        Money.format(total.feeMinor()),
                        NL));
            }
        }
        sb.append(String.format(Locale.ROOT, "Summary: routed=%d, rejected=%d%s",
                report.summary().routedCount(), report.summary().rejectedCount(), NL));
        return sb.toString();
    }
}
