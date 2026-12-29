package com.ac.security;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** 会话吊销：按用户维护 tokenVersion（改密/封禁 +1 使旧 token 全失效）与已吊销 jti 集合。
 *  M1 用内存实现；重启即全员重登（可接受），Redis 实现留接口。 */
public interface TokenRegistry {
  long tokenVersion(String userId);
  void bumpVersion(String userId);
  void revoke(String jti);
  boolean revoked(String jti);
  class InMemory implements TokenRegistry {
    private final Map<String, Long> versions = new ConcurrentHashMap<>();
    private final Set<String> revokedJti = ConcurrentHashMap.newKeySet();
    @Override public long tokenVersion(String userId) { return versions.getOrDefault(userId, 1L); }
    @Override public void bumpVersion(String userId) { versions.put(userId, tokenVersion(userId) + 1); }
    @Override public void revoke(String jti) { if (jti != null) revokedJti.add(jti); }
    @Override public boolean revoked(String jti) { return jti != null && revokedJti.contains(jti); }
  }
}
