package com.ac.security;
import java.util.Map;
import java.util.Set;

/** 三权分立 + 最小权限：默认拒绝。任何角色都不含 user:delete / audit:delete / key:export /
 *  reg:export:plain —— 明文导出走双人复核专用流程（见 docs/01 §4.3），不进常规矩阵。
 *  SUPER_ADMIN（超级管理员）：运营负责人角色，覆盖后台全部常规业务与审核动作（仍不含上述禁止类高危动作）。
 *  role 参数支持逗号分隔的多角色（任一角色拥有该动作即放行），未知名角色仍默认拒绝。 */
public class AccessPolicy {
  public static final Set<String> SYS_ADMIN = Set.of(
      "user:read", "user:create", "user:update", "user:disable",
      "role:read", "role:assign",
      "activity:read", "activity:create", "activity:update", "activity:publish", "activity:archive",
      "form:write", "form:read", "reg:read", "reg:reveal", "config:write", "stats:read");
  public static final Set<String> SEC_ADMIN = Set.of(
      "key:read", "key:rotate", "security:read", "security:manage",
      "blacklist:write", "reg:export:approve", "audit:read");
  public static final Set<String> AUD_ADMIN = Set.of(
      "audit:read", "audit:export", "audit:verify");
  public static final Set<String> ACT_EDITOR = Set.of(
      "activity:read", "activity:create", "activity:update", "activity:publish",
      "form:write", "stats:read");
  public static final Set<String> REG_REVIEWER = Set.of(
      "activity:read", "reg:read", "reg:review", "reg:checkin");
  public static final Set<String> DATA_ANALYST = Set.of(
      "stats:read", "reg:read", "reg:export:masked", "activity:read");
  public static final Set<String> SUPER_ADMIN = Set.of(
      "user:read", "user:create", "user:update", "user:disable",
      "role:read", "role:assign",
      "activity:read", "activity:create", "activity:update", "activity:publish", "activity:archive",
      "form:write", "form:read",
      "reg:read", "reg:review", "reg:reveal", "reg:checkin", "reg:export:masked", "reg:export:approve",
      "config:write", "stats:read",
      "key:read", "key:rotate", "security:read", "security:manage", "blacklist:write",
      "audit:read", "audit:export", "audit:verify");
  private static final Map<String, Set<String>> MATRIX = Map.of(
      "SYS_ADMIN", SYS_ADMIN, "SEC_ADMIN", SEC_ADMIN, "AUD_ADMIN", AUD_ADMIN,
      "ACT_EDITOR", ACT_EDITOR, "REG_REVIEWER", REG_REVIEWER, "DATA_ANALYST", DATA_ANALYST,
      "SUPER_ADMIN", SUPER_ADMIN);
  public boolean decide(String role, String action) {
    if (role == null || role.isBlank()) return false;
    for (String part : role.split(",")) {
      Set<String> s = MATRIX.get(part.trim());
      if (s != null && s.contains(action)) return true; }
    return false; }
  public void require(String role, String action) {
    if (!decide(role, action)) throw new ForbiddenException(role, action); }
}
