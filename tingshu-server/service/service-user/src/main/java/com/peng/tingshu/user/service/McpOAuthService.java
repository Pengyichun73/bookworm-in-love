package com.peng.tingshu.user.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.model.user.UserInfo;
import com.peng.tingshu.user.config.properties.McpOAuthProperties;
import com.peng.tingshu.user.mapper.UserInfoMapper;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
public class McpOAuthService {
    public static final List<String> SCOPES = List.of(
            "catalog:read", "lyrics:read_published", "recommendations:personalize",
            "library:read_self", "history:read_self", "community:read_public",
            "playback:read_self", "profile:read_self", "assistant:messages_read", "library:write",
            "community:write", "playback:write_self", "assistant:history_delete", "recommendations:refresh",
            "creator:read_own", "creator:metadata_write", "creator:subtitle_submit");
    private static final String REQUEST = "mcp:oauth:request:";
    private static final String CODE = "mcp:oauth:code:";
    private static final String REFRESH = "mcp:oauth:refresh:";
    private static final String ACCESS = "mcp:oauth:access:";
    private static final String REVOKED = "mcp:oauth:revoked:";
    private static final String FAMILY = "mcp:oauth:family:";
    private static final String SUBJECT = "mcp:oauth:subject:";
    private static final String ACCESS_FAMILY = "mcp:oauth:access-family:";
    private static final String BLOCK = "mcp:oauth:scope-block:";
    private static final String API_KEY = "mcp:key:";
    private static final String API_KEY_USER = "mcp:key:user:";
    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    private final UserInfoMapper users;
    private final McpOAuthProperties properties;
    private final PrivateKey privateKey;
    private final PublicKey publicKey;

    public McpOAuthService(StringRedisTemplate redis, ObjectMapper json, UserInfoMapper users, McpOAuthProperties properties) {
        this.redis = redis;
        this.json = json;
        this.users = users;
        this.properties = properties;
        KeyPair keys = loadKeys(properties);
        this.privateKey = keys.privateKey();
        this.publicKey = keys.publicKey();
    }

    public boolean enabled() { return properties.isEnabled() && privateKey != null && publicKey != null; }

    public Map<String, Object> metadata() {
        requireEnabled();
        return Map.of(
                "issuer", issuer(),
                "authorization_endpoint", issuer() + "/authorize",
                "token_endpoint", issuer() + "/token",
                "jwks_uri", issuer() + "/jwks",
                "revocation_endpoint", issuer() + "/revoke",
                "response_types_supported", List.of("code"),
                "grant_types_supported", List.of("authorization_code", "refresh_token"),
                "code_challenge_methods_supported", List.of("S256"),
                "token_endpoint_auth_methods_supported", authMethods(),
                "scopes_supported", SCOPES);
    }

    public Map<String, Object> jwks() {
        requireEnabled();
        RSAPublicKey key = (RSAPublicKey) publicKey;
        return Map.of("keys", List.of(Map.of(
                "kty", "RSA", "use", "sig", "alg", "RS256", "kid", "mcp-1",
                "n", unsigned(key.getModulus().toByteArray()), "e", unsigned(key.getPublicExponent().toByteArray()))));
    }

    public String begin(Map<String, String> query) {
        requireEnabled();
        validateRequest(query);
        String requestId = UUID.randomUUID().toString();
        Map<String, Object> pending = new LinkedHashMap<>();
        pending.put("clientId", query.get("client_id"));
        pending.put("redirectUri", query.get("redirect_uri"));
        pending.put("codeChallenge", query.get("code_challenge"));
        pending.put("state", query.get("state"));
        pending.put("resource", query.get("resource"));
        pending.put("requestedScopes", requestedScopes(query.get("scope")));
        write(REQUEST + requestId, pending, properties.getCodeTtl().toSeconds());
        return requestId;
    }

public String consentRedirect(String requestId) {
        requireEnabled();
        URI consent = URI.create(properties.getConsentUrl());
        boolean local = "http".equals(consent.getScheme()) && Set.of("localhost", "127.0.0.1", "[::1]").contains(consent.getHost());
        if (consent.getUserInfo() != null || consent.getQuery() != null || consent.getFragment() != null || !("/mcp/consent".equals(consent.getPath())) || !(local || "https".equals(consent.getScheme()))) throw invalid("授权页地址无效");
        return consent + "?request=" + url(requestId);
    }

        public Map<String, Object> consent(String requestId) {
        Map<String, Object> pending = requiredRequest(requestId);
        return Map.of(
                "clientId", pending.get("clientId"),
                "requestedScopes", pending.get("requestedScopes"),
                "availableScopes", SCOPES,
                "expiresInSeconds", properties.getCodeTtl().toSeconds());
    }

    public String approve(String requestId, List<String> scopes, long userId) {
        requireEnabled();
        Map<String, Object> pending = requiredRequest(requestId);
        if (pending.containsKey("userId")) throw invalid("授权请求已绑定其他登录状态");
        List<String> requested = strings(pending.get("requestedScopes"));
        List<String> granted = (scopes == null ? List.<String>of() : scopes).stream()
                .filter(scope -> requested.contains(scope) && SCOPES.contains(scope)).distinct().toList();
        if (granted.isEmpty()) throw invalid("请至少选择一项已申请的权限");
        String code = UUID.randomUUID().toString();
        Map<String, Object> approved = new LinkedHashMap<>(pending);
        approved.put("userId", userId);
        approved.put("scopes", granted);
        write(CODE + hash(code), approved, properties.getCodeTtl().toSeconds());
        redis.delete(REQUEST + requestId);
        return pending.get("redirectUri") + (String.valueOf(pending.get("redirectUri")).contains("?") ? "&" : "?")
                + "code=" + url(code) + "&state=" + url(String.valueOf(pending.get("state")));
    }

    public Map<String, Object> token(Map<String, String> form) {
        requireEnabled();
        String grant = form.get("grant_type");
        if ("authorization_code".equals(grant)) return exchange(form);
        if ("refresh_token".equals(grant)) return rotate(form);
        throw invalid("不支持的授权类型");
    }

    public void revoke(String token, String clientId) {
        if (!enabled() || !StringUtils.hasText(token) || !StringUtils.hasText(clientId)) return;
        Map<String, Object> refresh = read(REFRESH + hash(token));
        if (refresh != null && clientId.equals(refresh.get("clientId"))) {
            redis.opsForValue().set(FAMILY + refresh.get("family"), "revoked", properties.getRefreshTtl());
            redis.delete(REFRESH + hash(token));
            return;
        }
        Map<String, Object> claims = claims(token);
        if (claims != null && clientId.equals(claims.get("client_id"))) {
            long remaining = Math.max(1, number(claims.get("exp")) - Instant.now().getEpochSecond());
            redis.opsForValue().set(REVOKED + claims.get("jti"), "1", remaining, TimeUnit.SECONDS);
            redis.delete(ACCESS + claims.get("jti"));
        }
    }


    public void revokeSubject(long userId) {
        if (!enabled() || userId <= 0) return;
        String subjectKey = SUBJECT + userId;
        java.util.Set<String> members = redis.opsForSet().members(subjectKey);
        if (members != null) {
            for (String member : members) {
                if (member.startsWith("r:")) {
                    Map<String, Object> refresh = read(REFRESH + member.substring(2));
                    if (refresh != null) redis.opsForValue().set(FAMILY + refresh.get("family"), "revoked", properties.getRefreshTtl());
                    redis.delete(REFRESH + member.substring(2));
                } else if (member.startsWith("a:")) {
                    String[] parts = member.split(":", 3);
                    if (parts.length == 3) {
                        long remaining = Math.max(1, Long.parseLong(parts[2]) - Instant.now().getEpochSecond());
                        redis.opsForValue().set(REVOKED + parts[1], "1", remaining, TimeUnit.SECONDS);
                        redis.delete(ACCESS + parts[1]);
                    }
                }
            }
        }
        redis.delete(subjectKey);
    }

    public long subject(String token, String requiredScope) {
        requireEnabled();
        if (token != null && token.startsWith("bwm_")) {
            Map<String, Object> inspected = inspectKey(token);
            if (!strings(inspected.get("scopes")).contains(requiredScope)) throw new GuiguException(403, "MCP 权限不足");
            long userId = Long.parseLong(String.valueOf(inspected.get("sub")));
            if (userId <= 0) throw invalid("MCP 令牌无效或已撤销");
            return userId;
        }
        Map<String, Object> claims = claims(token);
        if (claims == null || redis.hasKey(REVOKED + claims.get("jti"))
                || !String.valueOf(claims.get("sub")).equals(redis.opsForValue().get(ACCESS + claims.get("jti")))) {
            throw invalid("MCP 令牌无效或已撤销");
        }
        String family = redis.opsForValue().get(ACCESS_FAMILY + claims.get("jti"));
        if (family != null && Boolean.TRUE.equals(redis.hasKey(FAMILY + family))) throw invalid("MCP 令牌无效或已撤销");
        if (family != null && Boolean.TRUE.equals(redis.opsForSet().isMember(BLOCK + family, requiredScope))) throw invalid("MCP 权限不足");
        if (!scopes(String.valueOf(claims.get("scope"))).contains(requiredScope)) throw invalid("MCP 权限不足");
        return Long.parseLong(String.valueOf(claims.get("sub")));
    }

    public List<Map<String, Object>> connections(long userId) {
        if (userId <= 0) return List.of();
        Map<String, Map<String, Object>> rows = new LinkedHashMap<>();
        for (Map<String, Object> refresh : activeRefreshes(userId)) {
            String family = String.valueOf(refresh.get("family"));
            List<String> granted = strings(refresh.get("scopes"));
            java.util.Set<String> blocked = redis.opsForSet().members(BLOCK + family);
            if (blocked != null && !blocked.isEmpty()) granted = granted.stream().filter(scope -> !blocked.contains(scope)).toList();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("family", family);
            row.put("clientId", refresh.get("clientId"));
            row.put("scopes", granted);
            row.put("createdAt", refresh.get("createdAt"));
            rows.put(family, row);
        }
        return List.copyOf(rows.values());
    }

    public void revokeFamily(long userId, String family) {
        if (family == null || !family.matches("[0-9a-fA-F-]{36}") || activeRefreshes(userId).stream().noneMatch(refresh -> family.equals(refresh.get("family")))) throw invalid("连接不存在");
        redis.opsForValue().set(FAMILY + family, "revoked", properties.getRefreshTtl());
        revokeFamilyAccess(userId, family);
    }

    public void blockScopes(long userId, String family, List<String> scopes) {
        if (family == null || !family.matches("[0-9a-fA-F-]{36}") || activeRefreshes(userId).stream().noneMatch(refresh -> family.equals(refresh.get("family")))) throw invalid("连接不存在");
        List<String> valid = (scopes == null ? List.<String>of() : scopes).stream().filter(SCOPES::contains).distinct().toList();
        if (valid.isEmpty()) throw invalid("没有可撤销的权限");
        redis.opsForSet().add(BLOCK + family, valid.toArray(String[]::new));
        redis.expire(BLOCK + family, properties.getRefreshTtl());
    }

    public Map<String, Object> inspect(String token) {
        requireEnabled();
        if (token != null && token.startsWith("bwm_")) return inspectKey(token);
        Map<String, Object> claims = claims(token);
        if (claims == null || Boolean.TRUE.equals(redis.hasKey(REVOKED + claims.get("jti")))
                || !String.valueOf(claims.get("sub")).equals(redis.opsForValue().get(ACCESS + claims.get("jti")))) throw invalid("MCP 令牌无效或已撤销");
        String family = redis.opsForValue().get(ACCESS_FAMILY + claims.get("jti"));
        if (family != null && Boolean.TRUE.equals(redis.hasKey(FAMILY + family))) throw invalid("MCP 令牌无效或已撤销");
        List<String> granted = scopes(String.valueOf(claims.get("scope")));
        if (family != null) {
            java.util.Set<String> blocked = redis.opsForSet().members(BLOCK + family);
            if (blocked != null && !blocked.isEmpty()) granted = granted.stream().filter(scope -> !blocked.contains(scope)).toList();
        }
        if (granted.isEmpty()) throw invalid("MCP 权限不足");
        return Map.of("active", true, "scopes", granted);
    }

    public Map<String, Object> createKey(long userId, String name, List<String> scopes) {
        requireEnabled();
        if (userId <= 0) throw invalid("请先登录");
        String label = name == null ? "" : name.trim();
        if (!label.matches("[\\p{L}\\p{N}][\\p{L}\\p{N} ._\\-]{0,39}")) throw invalid("密钥名称无效");
        List<String> granted = (scopes == null ? List.<String>of() : scopes).stream().filter(SCOPES::contains).distinct().toList();
        if (granted.isEmpty()) throw invalid("请至少选择一项权限");
        java.util.Set<String> existing = redis.opsForSet().members(API_KEY_USER + userId);
        if (existing != null && existing.size() >= 8) throw invalid("API 密钥数量已达上限");
        String id = UUID.randomUUID().toString();
        String secret = "bwm_" + b64(randomBytes(32));
        Map<String, Object> record = new LinkedHashMap<>();
        record.put("id", id);
        record.put("userId", userId);
        record.put("name", label);
        record.put("scopes", granted);
        record.put("prefix", secret.substring(0, 12));
        record.put("createdAt", Instant.now().toString());
        writePersistent(API_KEY + hash(secret), record);
        redis.opsForSet().add(API_KEY_USER + userId, id + ":" + hash(secret));
        Map<String, Object> created = new LinkedHashMap<>(record);
        created.put("secret", secret);
        return created;
    }

    public List<Map<String, Object>> keys(long userId) {
        if (userId <= 0) return List.of();
        java.util.Set<String> members = redis.opsForSet().members(API_KEY_USER + userId);
        if (members == null) return List.of();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (String member : members) {
            int split = member.indexOf(':');
            if (split < 1) continue;
            Map<String, Object> record = read(API_KEY + member.substring(split + 1));
            if (record == null || number(record.get("userId")) != userId) continue;
            Map<String, Object> row = new LinkedHashMap<>(record);
            row.remove("userId");
            rows.add(row);
        }
        return List.copyOf(rows);
    }

    public void revokeKey(long userId, String keyId) {
        if (keyId == null || !keyId.matches("[0-9a-fA-F-]{36}")) throw invalid("API 密钥不存在");
        java.util.Set<String> members = redis.opsForSet().members(API_KEY_USER + userId);
        if (members == null) throw invalid("API 密钥不存在");
        String member = members.stream().filter(item -> item.startsWith(keyId + ":")).findFirst().orElse(null);
        if (member == null) throw invalid("API 密钥不存在");
        redis.delete(API_KEY + member.substring(keyId.length() + 1));
        redis.opsForSet().remove(API_KEY_USER + userId, member);
    }

    private Map<String, Object> inspectKey(String token) {
        if (!token.matches("bwm_[A-Za-z0-9_-]{32,128}")) throw invalid("MCP 令牌无效或已撤销");
        Map<String, Object> record = read(API_KEY + hash(token));
        if (record == null) throw invalid("MCP 令牌无效或已撤销");
        List<String> granted = strings(record.get("scopes"));
        if (granted.isEmpty()) throw invalid("MCP 权限不足");
        return Map.of("active", true, "scopes", granted, "sub", String.valueOf(record.get("userId")), "clientId", "api-key");
    }

    private List<Map<String, Object>> activeRefreshes(long userId) {
        java.util.Set<String> members = redis.opsForSet().members(SUBJECT + userId);
        if (members == null) return List.of();
        List<Map<String, Object>> rows = new java.util.ArrayList<>();
        for (String member : members) {
            if (!member.startsWith("r:")) continue;
            Map<String, Object> refresh = read(REFRESH + member.substring(2));
            if (refresh == null || Boolean.TRUE.equals(refresh.get("used")) || number(refresh.get("userId")) != userId) continue;
            if (Boolean.TRUE.equals(redis.hasKey(FAMILY + refresh.get("family")))) continue;
            rows.add(refresh);
        }
        return rows;
    }

    private void revokeFamilyAccess(long userId, String family) {
        java.util.Set<String> members = redis.opsForSet().members(SUBJECT + userId);
        if (members == null) return;
        for (String member : members) {
            if (member.startsWith("r:")) {
                Map<String, Object> refresh = read(REFRESH + member.substring(2));
                if (refresh != null && family.equals(String.valueOf(refresh.get("family")))) redis.delete(REFRESH + member.substring(2));
            } else if (member.startsWith("a:")) {
                String[] parts = member.split(":", 3);
                if (parts.length == 3 && family.equals(redis.opsForValue().get(ACCESS_FAMILY + parts[1]))) {
                    long remaining = Math.max(1, Long.parseLong(parts[2]) - Instant.now().getEpochSecond());
                    redis.opsForValue().set(REVOKED + parts[1], "1", remaining, TimeUnit.SECONDS);
                    redis.delete(ACCESS + parts[1]);
                }
            }
        }
    }

    private Map<String, Object> exchange(Map<String, String> form) {
        String presented = form.get("code");
        String key = CODE + hash(presented);
        Map<String, Object> pending = read(key);
        redis.delete(key);
        if (pending == null || !challenge(form.get("code_verifier")).equals(pending.get("codeChallenge"))
                || !form.get("redirect_uri").equals(pending.get("redirectUri"))
                || !authenticateClient(form)
                || !form.get("client_id").equals(pending.get("clientId"))
                || !properties.getAudience().equals(form.get("resource"))) throw invalid("授权码、PKCE 或回调校验失败");
        return issue(number(pending.get("userId")), String.valueOf(pending.get("clientId")), strings(pending.get("scopes")), UUID.randomUUID().toString());
    }

    private Map<String, Object> rotate(Map<String, String> form) {
        String presented = form.get("refresh_token");
        String key = REFRESH + hash(presented);
        Map<String, Object> stored = read(key);
        if (stored == null || !authenticateClient(form) || !form.get("client_id").equals(stored.get("clientId"))) throw invalid("刷新令牌无效");
        String family = String.valueOf(stored.get("family"));
        if (Boolean.TRUE.equals(stored.get("used")) || redis.hasKey(FAMILY + family)) {
            redis.opsForValue().set(FAMILY + family, "revoked", properties.getRefreshTtl());
            redis.delete(key);
            throw invalid("检测到重复使用，已撤销该授权");
        }
        stored.put("used", true);
        write(key, stored, Math.max(30, properties.getRefreshTtl().toSeconds()));
        return issue(number(stored.get("userId")), String.valueOf(stored.get("clientId")), strings(stored.get("scopes")), family);
    }

    private Map<String, Object> issue(long userId, String clientId, List<String> scopes, String family) {
        UserInfo user = users.selectById(userId);
        if (user == null || !"1".equals(user.getStatus())) throw invalid("账号不可用");
        if (redis.hasKey(FAMILY + family)) throw invalid("授权已撤销");
        String refresh = UUID.randomUUID().toString();
        write(REFRESH + hash(refresh), Map.of("userId", userId, "clientId", clientId, "scopes", scopes, "family", family, "used", false, "createdAt", Instant.now().toString()), properties.getRefreshTtl().toSeconds());
        String jti = UUID.randomUUID().toString();
        long now = Instant.now().getEpochSecond();
        long exp = now + properties.getAccessTtl().toSeconds();
        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("iss", issuer());
        claims.put("sub", String.valueOf(userId));
        claims.put("aud", properties.getAudience());
        claims.put("client_id", clientId);
        claims.put("scope", String.join(" ", scopes));
        claims.put("jti", jti);
        claims.put("iat", now);
        claims.put("exp", exp);
        redis.opsForValue().set(ACCESS + jti, String.valueOf(userId), properties.getAccessTtl());
        redis.opsForValue().set(ACCESS_FAMILY + jti, family, properties.getAccessTtl());
        String subjectKey = SUBJECT + userId;
        redis.opsForSet().add(subjectKey, "r:" + hash(refresh), "a:" + jti + ":" + exp);
        redis.expire(subjectKey, properties.getRefreshTtl());
        return Map.of("access_token", sign(claims), "token_type", "Bearer", "expires_in", properties.getAccessTtl().toSeconds(),
                "refresh_token", refresh, "scope", String.join(" ", scopes));
    }

    private void validateRequest(Map<String, String> query) {
        McpOAuthProperties.McpClient client = client(query.get("client_id"));
        if (!"code".equals(query.get("response_type")) || client == null || !state(query.get("state"))
                || !"S256".equals(query.get("code_challenge_method")) || !challengeValue(query.get("code_challenge"))) throw invalid("授权请求不完整");
        URI redirect = URI.create(query.get("redirect_uri"));
        if (redirect.getUserInfo() != null || redirect.getFragment() != null || !Set.of("https", "http").contains(redirect.getScheme())
                || ("http".equals(redirect.getScheme()) && !Set.of("127.0.0.1", "localhost", "[::1]").contains(redirect.getHost()))) throw invalid("回调地址无效");
        if (!client.getRedirectUris().contains(query.get("redirect_uri"))) throw invalid("回调地址未预注册");
        if (!properties.getAudience().equals(query.get("resource"))) throw invalid("资源标识不匹配");
        if (requestedScopes(query.get("scope")).isEmpty()) throw invalid("未申请可用权限");
    }

    private Map<String, Object> requiredRequest(String requestId) {
        if (!state(requestId)) throw invalid("授权请求无效");
        Map<String, Object> pending = read(REQUEST + requestId);
        if (pending == null) throw invalid("授权请求已过期");
        return pending;
    }

    private List<String> requestedScopes(String raw) {
        return scopes(raw).stream().filter(SCOPES::contains).distinct().toList();
    }

    private List<String> scopes(String raw) {
        if (!StringUtils.hasText(raw)) return List.of();
        return List.of(raw.trim().split("\\s+")).stream().filter(StringUtils::hasText).distinct().toList();
    }

    private List<String> strings(Object value) {
        if (!(value instanceof List<?> values)) return List.of();
        List<String> result = new ArrayList<>();
        for (Object item : values) if (item instanceof String text && SCOPES.contains(text)) result.add(text);
        return result;
    }

    private String sign(Map<String, Object> claims) {
        try {
            String header = b64(json.writeValueAsBytes(Map.of("alg", "RS256", "typ", "JWT", "kid", "mcp-1")));
            String body = b64(json.writeValueAsBytes(claims));
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initSign(privateKey);
            signature.update((header + "." + body).getBytes(StandardCharsets.US_ASCII));
            return header + "." + body + "." + b64(signature.sign());
        } catch (Exception failure) { throw new IllegalStateException("MCP token signing failed", failure); }
    }

    private Map<String, Object> claims(String token) {
        try {
            String[] parts = token.split("\\.");
            if (parts.length != 3) return null;
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initVerify(publicKey);
            signature.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
            if (!signature.verify(Base64.getUrlDecoder().decode(parts[2]))) return null;
            Map<String, Object> claims = json.readValue(Base64.getUrlDecoder().decode(parts[1]), new TypeReference<>() { });
            if (!issuer().equals(claims.get("iss")) || !properties.getAudience().equals(claims.get("aud"))
                    || number(claims.get("exp")) <= Instant.now().getEpochSecond()) return null;
            return claims;
        } catch (Exception failure) { return null; }
    }

    private record KeyPair(PrivateKey privateKey, PublicKey publicKey) { }

    private static KeyPair loadKeys(McpOAuthProperties properties) {
        if (!properties.isEnabled()) return new KeyPair(null, null);
        if (!StringUtils.hasText(properties.getPrivateKeyPem()) || !StringUtils.hasText(properties.getPublicKeyPem())) {
            throw new IllegalStateException("MCP OAuth requires configured RSA keys");
        }
        try {
            KeyFactory factory = KeyFactory.getInstance("RSA");
            PrivateKey privateKey = factory.generatePrivate(new PKCS8EncodedKeySpec(pem(properties.getPrivateKeyPem())));
            PublicKey publicKey = factory.generatePublic(new X509EncodedKeySpec(pem(properties.getPublicKeyPem())));
            return new KeyPair(privateKey, publicKey);
        } catch (Exception failure) { throw new IllegalStateException("MCP OAuth key configuration is invalid", failure); }
    }

    private static byte[] pem(String value) {
        String body = value.replace("\\n", "\n").replaceAll("-----BEGIN [A-Z ]+-----", "").replaceAll("-----END [A-Z ]+-----", "").replaceAll("\\s", "");
        return Base64.getDecoder().decode(body);
    }

    private void requireEnabled() { if (!enabled()) throw new GuiguException(503, "MCP 授权服务尚未启用"); }
    private void write(String key, Object value, long seconds) { try { redis.opsForValue().set(key, json.writeValueAsString(value), seconds, TimeUnit.SECONDS); } catch (Exception failure) { throw new IllegalStateException(failure); } }
    private void writePersistent(String key, Object value) { try { redis.opsForValue().set(key, json.writeValueAsString(value)); } catch (Exception failure) { throw new IllegalStateException(failure); } }
    private byte[] randomBytes(int size) { byte[] value = new byte[size]; new java.security.SecureRandom().nextBytes(value); return value; }
    private Map<String, Object> read(String key) { try { String raw = redis.opsForValue().get(key); return raw == null ? null : json.readValue(raw, new TypeReference<>() { }); } catch (Exception failure) { return null; } }
    private String challenge(String verifier) { try { if (!verifier.matches("[A-Za-z0-9._~-]{43,128}")) throw invalid("PKCE 校验值无效"); return b64(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII))); } catch (GuiguException failure) { throw failure; } catch (Exception failure) { throw new IllegalStateException(failure); } }
    private McpOAuthProperties.McpClient client(String value) {
        if (value == null || !value.matches("[A-Za-z0-9._~\\-]{8,200}")) return null;
        return properties.getClients().stream().filter(item -> value.equals(item.getClientId())).findFirst().orElse(null);
    }

    private boolean authenticateClient(Map<String, String> form) {
        McpOAuthProperties.McpClient client = client(form.get("client_id"));
        if (client == null) return false;
        if (!StringUtils.hasText(client.getClientSecret())) return true;
        return StringUtils.hasText(form.get("client_secret")) && MessageDigest.isEqual(
                client.getClientSecret().getBytes(StandardCharsets.UTF_8),
                form.get("client_secret").getBytes(StandardCharsets.UTF_8));
    }

    private List<String> authMethods() {
        boolean secret = properties.getClients().stream().anyMatch(item -> StringUtils.hasText(item.getClientSecret()));
        boolean open = properties.getClients().stream().anyMatch(item -> !StringUtils.hasText(item.getClientSecret()));
        java.util.ArrayList<String> methods = new java.util.ArrayList<>();
        if (secret) {
            methods.add("client_secret_post");
            methods.add("client_secret_basic");
        }
        if (open || methods.isEmpty()) methods.add("none");
        return List.copyOf(methods);
    }
    private boolean state(String value) { return value != null && value.matches("[A-Za-z0-9._~-]{16,200}"); }
    private boolean challengeValue(String value) { return value != null && value.matches("[A-Za-z0-9_-]{43}"); }
    private long number(Object value) { return value instanceof Number number ? number.longValue() : Long.parseLong(String.valueOf(value)); }
    private String hash(String value) { try { return b64(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); } catch (Exception failure) { throw new IllegalStateException(failure); } }
    private String issuer() { return properties.getIssuer().replaceAll("/$", ""); }
    private String b64(byte[] value) { return Base64.getUrlEncoder().withoutPadding().encodeToString(value); }
    private String unsigned(byte[] value) { return b64(value[0] == 0 ? java.util.Arrays.copyOfRange(value, 1, value.length) : value); }
    private String url(String value) { return java.net.URLEncoder.encode(value, StandardCharsets.UTF_8); }
    private GuiguException invalid(String message) { return new GuiguException(400, message); }
}
