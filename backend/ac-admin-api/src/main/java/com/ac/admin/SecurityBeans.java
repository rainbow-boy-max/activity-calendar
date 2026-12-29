package com.ac.admin;
import com.ac.security.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
@Configuration
public class SecurityBeans {
  @Bean public Argon2idHasher argon2() { return new Argon2idHasher(); }
  @Bean public Totp totp() { return new Totp(1); }
  @Bean public TokenRegistry tokenRegistry(org.springframework.jdbc.core.JdbcTemplate db) { return new com.ac.admin.DbTokenRegistry(db); }
  @Bean public LockoutService lockout() { return new LockoutService(); }
  @Bean public AccessPolicy accessPolicy() { return new AccessPolicy(); }
  @Bean public JwtService jwt(@Value("${ac.jwt.secret:}") String secretB64) {
    if (secretB64 == null || secretB64.isBlank())
      throw new IllegalStateException("AC_JWT_SECRET 未配置：生产禁止默认密钥");
    return new JwtService(secretB64, 8 * 3600); }
}
