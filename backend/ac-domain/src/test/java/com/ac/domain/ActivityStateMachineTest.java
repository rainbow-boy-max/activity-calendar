package com.ac.domain;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
public class ActivityStateMachineTest {
  private final ActivityStateMachine sm = new ActivityStateMachine();
  @Test void draftToPublished() { assertTrue(sm.canTransition("DRAFT","PUBLISHED")); }
  @Test void draftToPending() { assertTrue(sm.canTransition("DRAFT","PENDING")); }
  @Test void pendingToPublished() { assertTrue(sm.canTransition("PENDING","PUBLISHED")); }
  @Test void publishUnpublishCycle() { assertTrue(sm.canTransition("PUBLISHED","UNPUBLISHED")); assertTrue(sm.canTransition("UNPUBLISHED","PUBLISHED")); }
  @Test void publishToEnded() { assertTrue(sm.canTransition("PUBLISHED","ENDED")); assertTrue(sm.canTransition("UNPUBLISHED","ENDED")); }
  @Test void endedToArchived() { assertTrue(sm.canTransition("ENDED","ARCHIVED")); }
  @Test void endedCannotRepublish() { assertFalse(sm.canTransition("ENDED","PUBLISHED")); }
  @Test void archivedIsTerminal() { for (String to : new String[]{"DRAFT","PENDING","PUBLISHED","UNPUBLISHED","ENDED","ARCHIVED"}) assertFalse(sm.canTransition("ARCHIVED", to)); }
  @Test void draftCannotJumpToEnded() { assertFalse(sm.canTransition("DRAFT","ENDED")); }
  @Test void draftCannotUnpublish() { assertFalse(sm.canTransition("DRAFT","UNPUBLISHED")); }
  @Test void unknownStatesRejected() { assertFalse(sm.canTransition("FOO","PUBLISHED")); assertFalse(sm.canTransition("DRAFT","BAR")); }
}
