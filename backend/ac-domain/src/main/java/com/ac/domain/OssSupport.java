package com.ac.domain;
import com.ac.crypto.CipherProvider;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.*;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

/** 对象存储统一实现：LOCAL 本地卷（默认开箱即用）或 S3 兼容协议（腾讯云 COS / 阿里云 OSS / 七牛 Kodo / MinIO）。
 *  SecretKey 用 SM4-GCM 加密落库，读取配置永不返回密钥明文。 */
public class OssSupport {
  private final JdbcTemplate db;
  private final CipherProvider crypto;
  private final Path localDir;
  public OssSupport(JdbcTemplate db, CipherProvider crypto) {
    this(db, crypto, System.getenv().getOrDefault("AC_MEDIA_DIR", "/app/media-data"));
  }
  public OssSupport(JdbcTemplate db, CipherProvider crypto, String localDir) {
    this.db = db; this.crypto = crypto; this.localDir = Paths.get(localDir);
  }

  public Map<String,Object> configForClient() {
    Map<String,Object> r = row();
    Map<String,Object> m = new LinkedHashMap<>();
    m.put("provider", r.get("provider")); m.put("endpoint", r.get("endpoint")); m.put("bucket", r.get("bucket"));
    m.put("region", r.get("region")); m.put("publicUrl", r.get("public_url")); m.put("enabled", ((Number) r.get("enabled")).intValue() == 1);
    String ak = decCtx((String) r.get("access_key_enc"), "oss.ak");
    m.put("accessKey", maskKey(ak)); m.put("hasSecretKey", r.get("secret_key_enc") != null);
    return m;
  }

  public void saveConfig(Map<String,Object> body) {
    Map<String,Object> cur = row();
    String provider = str(body.get("provider"), "LOCAL");
    String ak = str(body.get("accessKey"), "");
    String sk = str(body.get("secretKey"), "");
    String akEnc = ak.isEmpty() ? (String) cur.get("access_key_enc") : crypto.seal(ak.getBytes(StandardCharsets.UTF_8), "oss.ak");
    String skEnc = sk.isEmpty() ? (String) cur.get("secret_key_enc") : crypto.seal(sk.getBytes(StandardCharsets.UTF_8), "oss.sk");
    db.update("UPDATE sys_oss_config SET provider=?, endpoint=?, bucket=?, region=?, public_url=?, access_key_enc=?, secret_key_enc=?, enabled=?, updated_at=now() WHERE id=1",
        provider, str(body.get("endpoint"), ""), str(body.get("bucket"), ""), str(body.get("region"), ""), str(body.get("publicUrl"), ""),
        akEnc, skEnc, Boolean.parseBoolean(String.valueOf(body.getOrDefault("enabled", false))) && !"LOCAL".equals(provider) ? 1 : 0);
  }

  public String testConnection() {
    Map<String,Object> r = row();
    String provider = (String) r.get("provider");
    boolean enabled = ((Number) r.get("enabled")).intValue() == 1;
    if ("LOCAL".equals(provider) || !enabled) {
      try { Files.createDirectories(localDir); Path probe = localDir.resolve(".probe"); Files.writeString(probe, "ok"); Files.delete(probe); return "本地存储正常，目录可读写"; }
      catch (Exception e) { throw new IllegalStateException("本地存储目录不可写: " + e.getMessage()); }
    }
    S3Client client = s3Client(r);
    client.headBucket(HeadBucketRequest.builder().bucket((String) r.get("bucket")).build());
    return "连接成功（bucket=" + r.get("bucket") + " 可达）";
  }

  /** 上传文件：返回可直接放入 img.src 的稳定 URL（永不过期） */
  public String upload(byte[] data, String mime) throws IOException {
    if (data == null || data.length == 0) throw new IllegalArgumentException("文件为空");
    if (data.length > 20 * 1024 * 1024) throw new IllegalArgumentException("文件超过 20MB 限制");
    String ext = extOf(mime, data);
    Map<String,Object> cfg = row();
    String provider = String.valueOf(cfg.get("provider"));
    boolean useCloud = ((Number) cfg.get("enabled")).intValue() == 1 && !"LOCAL".equals(provider);
    String ym = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMM"));
    String uuid = UUID.randomUUID().toString().replace("-", "");
    String key = "uploads/" + ym + "/" + uuid + "." + ext;
    String id = uuid;
    if (useCloud) {
      s3Client(cfg).putObject(PutObjectRequest.builder().bucket(String.valueOf(cfg.get("bucket"))).key(key).contentType(mime).build(),
          RequestBody.fromBytes(data));
      db.update("INSERT INTO sys_media_item(id, local_flag, object_key, mime, size) VALUES (?,0,?,?,?)", id, key, mime, data.length);
    } else {
      Path dir = localDir.resolve(ym); Files.createDirectories(dir);
      Files.write(dir.resolve(uuid + "." + ext), data);
      db.update("INSERT INTO sys_media_item(id, local_flag, object_key, mime, size) VALUES (?,1,?,?,?)", id, ym + "/" + uuid + "." + ext, mime, data.length);
    }
    return "/api/c/media/item/" + id;
  }

  /** C 端读取：本地直接给字节，云端返回重定向地址 */
  public Map<String,Object> resolveForRead(String id) {
    if (id == null || !id.matches("[a-f0-9]{32}")) return null;
    List<Map<String,Object>> rs = db.queryForList("SELECT local_flag, object_key, mime FROM sys_media_item WHERE id = ?", id);
    if (rs.isEmpty()) return null;
    Map<String,Object> r = rs.get(0);
    String key = String.valueOf(r.get("object_key")), mime = String.valueOf(r.get("mime"));
    Map<String,Object> out = new HashMap<>();
    if (((Number) r.get("local_flag")).intValue() == 1) {
      try { out.put("data", Files.readAllBytes(localDir.resolve(key))); out.put("mime", mime); } catch (IOException e) { return null; }
      return out;
    }
    Map<String,Object> cfg = row();
    String publicUrl = cfg.get("public_url") == null ? "" : String.valueOf(cfg.get("public_url")).trim();
    String target;
    if (!publicUrl.isEmpty()) {
      target = (publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length()-1) : publicUrl) + "/" + key;
    } else {
      S3Presigner pres = S3Presigner.builder()
          .endpointOverride(URI.create(String.valueOf(cfg.get("endpoint"))))
          .region(Region.of(String.valueOf(cfg.getOrDefault("region", "auto"))))
          .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(
              decCtx(cfg.get("access_key_enc") == null ? null : String.valueOf(cfg.get("access_key_enc")), "oss.ak"), decCtx(cfg.get("secret_key_enc") == null ? null : String.valueOf(cfg.get("secret_key_enc")), "oss.sk"))))
          .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
          .build();
      GetObjectPresignRequest p = GetObjectPresignRequest.builder()
          .signatureDuration(Duration.ofMinutes(30))
          .getObjectRequest(b -> b.bucket(String.valueOf(cfg.get("bucket"))).key(key)).build();
      target = pres.presignGetObject(p).url().toString();
    }
    out.put("redirect", target);
    return out;
  }

  private S3Client s3Client(Map<String,Object> r) {
    return S3Client.builder()
        .endpointOverride(URI.create(String.valueOf(r.get("endpoint"))))
        .region(Region.of(String.valueOf(r.getOrDefault("region", "auto"))))
        .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(
            decCtx((String) r.get("access_key_enc"), "oss.ak"), decCtx((String) r.get("secret_key_enc"), "oss.sk"))))
        .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
        .build();
  }
  private Map<String,Object> row() {
    List<Map<String,Object>> rs = db.queryForList("SELECT * FROM sys_oss_config WHERE id = 1");
    if (rs.isEmpty()) throw new IllegalStateException("OSS 配置表未初始化");
    return rs.get(0);
  }
  // AK 用 oss.ak 加密，SK 用 oss.sk：分别判断长度不可靠，按尝试解密判定上下文
  private String decCtx(String enc, String ctx) { if (enc == null || enc.isEmpty()) return ""; return new String(crypto.open(enc, ctx), StandardCharsets.UTF_8); }
  private String maskKey(String ak) {
    if (ak == null || ak.isEmpty()) return "";
    return ak.length() <= 4 ? "****" : ak.substring(0, 2) + "****" + ak.substring(ak.length()-2);
  }
  private static String str(Object v, String def) { return v == null ? def : String.valueOf(v).trim(); }
  private static String extOf(String mime, byte[] data) {
    if (mime != null) {
      if (mime.contains("png")) return "png";
      if (mime.contains("webp")) return "webp";
      if (mime.contains("gif")) return "gif";
      if (mime.contains("mp4")) return "mp4";
      if (mime.contains("webm")) return "webm";
      if (mime.contains("jpeg") || mime.contains("jpg")) return "jpg";
    }
    if (data.length > 4 && (data[0]&0xFF)==0x89 && data[1]=='P') return "png";
    return "jpg";
  }
}
