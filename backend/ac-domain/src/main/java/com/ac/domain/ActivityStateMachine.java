package com.ac.domain;
import java.util.Map;
import java.util.Set;

/** 活动状态机（docs/01 A-1）：DRAFT→PUBLISHED 可跳过 PENDING 快速发布；ARCHIVED 终态 */
public class ActivityStateMachine {
  public enum State { DRAFT, PENDING, PUBLISHED, UNPUBLISHED, ENDED, ARCHIVED }
  private static final Map<State, Set<State>> TRANSITIONS = Map.of(
      State.DRAFT,      Set.of(State.PENDING, State.PUBLISHED),
      State.PENDING,    Set.of(State.PUBLISHED),
      State.PUBLISHED,  Set.of(State.UNPUBLISHED, State.ENDED),
      State.UNPUBLISHED,Set.of(State.PUBLISHED, State.ENDED),
      State.ENDED,      Set.of(State.ARCHIVED),
      State.ARCHIVED,   Set.of());
  public boolean canTransition(String from, String to) {
    try { return TRANSITIONS.getOrDefault(State.valueOf(from), Set.of()).contains(State.valueOf(to)); }
    catch (IllegalArgumentException e) { return false; } }
  public void require(String from, String to) {
    if (!canTransition(from, to)) throw new IllegalTransitionException(from, to); }
}
