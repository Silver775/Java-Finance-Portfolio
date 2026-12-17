package com.finportfolio.risklens.domain;

/** One rule contribution to a risk evaluation. */
public record RuleHit(String code, int points, String description) {
}
