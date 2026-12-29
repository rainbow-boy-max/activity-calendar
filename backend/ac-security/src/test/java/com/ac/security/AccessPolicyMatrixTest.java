package com.ac.security;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

/** 越权矩阵：6 角色 × 14 动作 = 84 用例（等保三级 7.4 访问控制） */
public class AccessPolicyMatrixTest {
  private final AccessPolicy policy = new AccessPolicy();
  static List<String[]> matrix() {
    List<String[]> rows = new ArrayList<>();
    String[] roles = { "SYS_ADMIN", "SEC_ADMIN", "AUD_ADMIN", "ACT_EDITOR", "REG_REVIEWER", "DATA_ANALYST" };
    String[] actions = { "user:read", "user:create", "role:assign", "audit:read", "audit:export", "audit:verify",
        "key:rotate", "security:manage", "activity:create", "activity:publish", "reg:review",
        "reg:export:masked", "reg:export:plain", "user:delete" };
    for (String r : roles) for (String a : actions) rows.add(new String[]{ r, a });
    return rows; }
  @ParameterizedTest(name = "{0} x {1}")
  @MethodSource("matrix")
  void matrixHolds(String role, String action) {
    boolean expect = switch (role) {
      case "SYS_ADMIN"    -> action.equals("user:read") || action.equals("user:create") || action.equals("role:assign") || action.equals("activity:create") || action.equals("activity:publish");
      case "SEC_ADMIN"    -> action.equals("key:rotate") || action.equals("security:manage") || action.equals("audit:read");
      case "AUD_ADMIN"    -> action.equals("audit:read") || action.equals("audit:export") || action.equals("audit:verify");
      case "ACT_EDITOR"   -> action.equals("activity:create") || action.equals("activity:publish");
      case "REG_REVIEWER" -> action.equals("reg:review");
      case "DATA_ANALYST" -> action.equals("reg:export:masked");
      default -> false; };
    assertEquals(expect, policy.decide(role, action), role + " x " + action); }
  @org.junit.jupiter.api.Test void everyRoleDeniesIrreversibleActions() {
    for (String role : List.of("SYS_ADMIN", "SEC_ADMIN", "AUD_ADMIN", "ACT_EDITOR", "REG_REVIEWER", "DATA_ANALYST")) {
      assertFalse(policy.decide(role, "user:delete"));
      assertFalse(policy.decide(role, "reg:export:plain"));
      assertFalse(policy.decide(role, "audit:delete"));
      assertFalse(policy.decide(role, "key:export")); } }
  @org.junit.jupiter.api.Test void unknownRoleAndActionDenied() {
    assertFalse(policy.decide("NO_SUCH_ROLE", "user:read"), "未知名角色默认拒绝");
    assertFalse(policy.decide("SUPER_ADMIN", "nonexistent:action"));
    assertFalse(policy.decide("SYS_ADMIN", "nonexistent:action")); }
  @org.junit.jupiter.api.Test void requireThrowsForbidden() {
    assertThrows(ForbiddenException.class, () -> policy.require("ACT_EDITOR", "user:create")); }

  @org.junit.jupiter.api.Test void superAdminCoversBusinessAndReviewButDeniesIrreversible() {
    assertTrue(policy.decide("SUPER_ADMIN", "reg:review"));
    assertTrue(policy.decide("SUPER_ADMIN", "activity:update"));
    assertTrue(policy.decide("SUPER_ADMIN", "form:write"));
    assertTrue(policy.decide("SUPER_ADMIN", "audit:read"));
    for (String forbidden : List.of("user:delete", "audit:delete", "key:export", "reg:export:plain"))
      assertFalse(policy.decide("SUPER_ADMIN", forbidden), "超管也不得拥有禁止类动作 " + forbidden); }
  @org.junit.jupiter.api.Test void multiRoleUnionWorks() {
    assertTrue(policy.decide("SYS_ADMIN,SUPER_ADMIN", "reg:review"));
    assertTrue(policy.decide("SYS_ADMIN,REG_REVIEWER", "reg:review"));
    assertTrue(policy.decide("SEC_ADMIN,AUD_ADMIN", "audit:verify"));
    assertFalse(policy.decide("SYS_ADMIN,ACT_EDITOR", "reg:review"));
    assertFalse(policy.decide("SYS_ADMIN,SUPER_ADMIN", "user:delete")); }
}
