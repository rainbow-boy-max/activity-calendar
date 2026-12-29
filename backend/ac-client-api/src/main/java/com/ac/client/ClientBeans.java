package com.ac.client;
import com.ac.crypto.BcSmCipherProvider;
import com.ac.crypto.CipherProvider;
import com.ac.crypto.Sm2Envelope;
import com.ac.security.JwtService;
import com.ac.security.TokenRegistry;
import com.ac.security.LockoutService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
@Configuration
public class ClientBeans {
  @Bean public CipherProvider cipher(@Value("${ac.crypto.kek-b64:}") String kek) {
    if (kek == null || kek.isBlank()) throw new IllegalStateException("AC_KEK_B64 未配置");
    return BcSmCipherProvider.fromBase64(kek); }
  @Bean public Sm2Envelope sm2() { return new Sm2Envelope(); }
  @Bean public JwtService jwt(@Value("${ac.jwt.secret:}") String secretB64) {
    if (secretB64 == null || secretB64.isBlank()) throw new IllegalStateException("AC_JWT_SECRET 未配置");
    return new JwtService(secretB64, 2 * 3600); }
  @Bean public TokenRegistry tokenRegistry() { return new TokenRegistry.InMemory(); }
  @Bean public LockoutService lockout() { return new LockoutService(); }
}
