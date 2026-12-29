package com.ac.admin;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** M1 的用户存取：直接 JDBC（MyBatis-Plus 在 M2 接入业务域时再引入） */
@Repository
public class UserStore {
  private final JdbcTemplate db;
  public UserStore(JdbcTemplate db) { this.db = db; }
  public record User(long id, String username, String passwordHash, int status, String mfaType, String mfaSecret) {}
  public Optional<User> byUsername(String username) {
    List<Map<String,Object>> rs = db.queryForList(
        "SELECT id, username, password_hash, status, mfa_type, mfa_secret_enc FROM sys_user WHERE username = ? AND deleted = 0", username);
    return rs.stream().findFirst().map(UserStore::map); }
  public Optional<User> byId(long id) {
    List<Map<String,Object>> rs = db.queryForList(
        "SELECT id, username, password_hash, status, mfa_type, mfa_secret_enc FROM sys_user WHERE id = ? AND deleted = 0", id);
    return rs.stream().findFirst().map(UserStore::map); }
  public boolean verifyPassword(long id, String raw) {
    Optional<User> u = byId(id);
    return u.isPresent() && new com.ac.security.Argon2idHasher().verify(raw == null ? "" : raw, u.get().passwordHash()); }
  public String usernameOf(long id) {
    List<String> r = db.queryForList("SELECT username FROM sys_user WHERE id = ?", String.class, id);
    return r.isEmpty() ? String.valueOf(id) : r.get(0); }
  public void markPwdUpdated(long id) {
    db.update("UPDATE sys_user SET pwd_updated_at = now() WHERE id = ?", id); }
  public boolean pwdUpdatedAtIsNull(long id) {
    Long n = db.queryForObject("SELECT count(*) FROM sys_user WHERE id = ? AND pwd_updated_at IS NULL", Long.class, id);
    return n != null && n > 0; }
  public boolean anyEnabledAdmin() {
    Long n = db.queryForObject(
        "SELECT count(*) FROM sys_user u JOIN sys_user_role ur ON ur.user_id = u.id JOIN sys_role r ON r.id = ur.role_id WHERE r.code = 'SYS_ADMIN' AND u.status = 1 AND u.deleted = 0", Long.class);
    return n != null && n > 0; }
  public long createUser(String username, String passwordHash) {
    long id = UUID.randomUUID().getMostSignificantBits() & Long.MAX_VALUE;
    db.update("INSERT INTO sys_user(id, username, password_hash, status) VALUES (?,?,?,1)", id, username, passwordHash);
    return id; }
  public void assignRole(long userId, String roleCode) {
    db.update("INSERT INTO sys_user_role(user_id, role_id) SELECT ?, id FROM sys_role WHERE code = ? ON CONFLICT DO NOTHING", userId, roleCode); }
  public List<String> rolesOf(long userId) {
    return db.queryForList("SELECT r.code FROM sys_role r JOIN sys_user_role ur ON ur.role_id = r.id WHERE ur.user_id = ?", String.class, userId); }
  public void updatePassword(long userId, String passwordHash) {
    db.update("UPDATE sys_user SET password_hash = ?, pwd_updated_at = now() WHERE id = ?", passwordHash, userId); }
  public void setMfa(long userId, String type, String secretB32) {
    db.update("UPDATE sys_user SET mfa_type = ?, mfa_secret_enc = ? WHERE id = ?", type, secretB32, userId); }
  public void recordLogin(long userId, String ip) {
    db.update("UPDATE sys_user SET last_login_at = now(), last_login_ip = ? WHERE id = ?", ip, userId); }
  private static User map(Map<String,Object> r) {
    return new User(((Number) r.get("id")).longValue(), (String) r.get("username"),
        (String) r.get("password_hash"), ((Number) r.get("status")).intValue(),
        (String) r.get("mfa_type"), (String) r.get("mfa_secret_enc")); }
}
