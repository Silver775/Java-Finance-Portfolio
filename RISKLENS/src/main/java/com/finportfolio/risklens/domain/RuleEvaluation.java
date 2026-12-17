package com.finportfolio.risklens.domain;

import java.util.List;

/** Result of applying every rule: raw score, capped score, decision and ordered hits. */
public record RuleEvaluation(int rawScore, int score, Decision decision, List<RuleHit> hits) {

    public RuleEvaluation {
        hits = List.copyOf(hits);
    }
}
