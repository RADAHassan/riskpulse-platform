package com.fintech.risk.domain;

/** Résultat de l'application de la politique : décision et raison. */
public record PolicyOutcome(RiskDecision decision, DecisionReason reason) { }