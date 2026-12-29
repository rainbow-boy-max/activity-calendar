package com.ac.admin;
import com.ac.crypto.BcSmCipherProvider;
import com.ac.crypto.CipherProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import java.util.Base64;
@Configuration
public class CryptoConfig {
  @Value("${ac.crypto.kek-b64:}") private String kek;
  @Bean public CipherProvider cipherProvider() {
    String k = (kek == null || kek.isBlank())
        ? Base64.getEncoder().encodeToString(new byte[32]) : kek;
    if (kek == null || kek.isBlank())
      throw new IllegalStateException("AC_KEK_B64 未配置：生产禁止使用默认密钥");
    return BcSmCipherProvider.fromBase64(k);
  }
}
