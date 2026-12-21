package com.peng.tingshu.user.service;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.peng.tingshu.common.constant.RedisConstant;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.rabbit.constant.MqConst;
import com.peng.tingshu.common.rabbit.service.RabbitService;
import com.peng.tingshu.model.user.UserInfo;
import com.peng.tingshu.user.config.properties.WebOAuthProperties;
import com.peng.tingshu.user.mapper.UserInfoMapper;
import com.peng.tingshu.user.mapper.WebUserRoleMapper;
import com.peng.tingshu.user.mapper.UserOAuthBindingMapper;
import com.peng.tingshu.user.model.UserOAuthBinding;
import com.peng.tingshu.user.vo.*;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.jwt.Jwt;
import org.springframework.security.jwt.JwtHelper;
import org.springframework.security.jwt.crypto.sign.RsaSigner;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
public class WebAuthService {

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.peng.tingshu.common.rabbit.service.SearchIndexNotifications searchNotifications;

    private static final String LOGIN_FAIL_KEY_PREFIX = "auth:login:fail:";
    private static final String OAUTH_STATE_KEY_PREFIX = "auth:oauth:state:";
    private static final int MAX_LOGIN_FAILS = 5;
    private static final long LOGIN_LOCK_MINUTES = 15;
    private static final long OAUTH_STATE_TTL_SECONDS = 300;
    private static final String DEFAULT_AVATAR_URL = "/avatars/listener-mint.svg";

    private final UserInfoMapper userInfoMapper;
    private final WebUserRoleMapper roleMapper;
    private final UserOAuthBindingMapper oauthBindingMapper;
    private final PasswordHashService passwordHashService;
    private final StringRedisTemplate redisTemplate;
    private final RsaSigner rsaSigner;
    private final RabbitService rabbitService;
    private final WebOAuthProperties oauthProperties;
    private final McpOAuthService mcpOAuth;
    private final HttpClient httpClient;

    public WebAuthService(
            UserInfoMapper userInfoMapper,
            WebUserRoleMapper roleMapper,
            UserOAuthBindingMapper oauthBindingMapper,
            PasswordHashService passwordHashService,
            StringRedisTemplate redisTemplate,
            RsaSigner rsaSigner,
            RabbitService rabbitService,
            WebOAuthProperties oauthProperties,
            McpOAuthService mcpOAuth) {
        this.userInfoMapper = userInfoMapper;
        this.roleMapper = roleMapper;
        this.oauthBindingMapper = oauthBindingMapper;
        this.passwordHashService = passwordHashService;
        this.redisTemplate = redisTemplate;
        this.rsaSigner = rsaSigner;
        this.rabbitService = rabbitService;
        this.oauthProperties = oauthProperties;
        this.mcpOAuth = mcpOAuth;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    public Map<String, Object> register(WebRegisterRequest request) {
        if (request == null) {
            throw new GuiguException(201, "注册参数不能为空");
        }
        String account = trimToEmpty(request.getAccount());
        if (!passwordHashService.isValidAccount(account)) {
            throw new GuiguException(201, "账号需为 3-32 位字母开头的用户名或 11 位手机号");
        }
        passwordHashService.validatePasswordStrength(request.getPassword());
        if (StringUtils.hasText(request.getConfirmPassword())
                && !request.getPassword().equals(request.getConfirmPassword())) {
            throw new GuiguException(201, "两次输入的密码不一致");
        }

        boolean isPhone = passwordHashService.isPhone(account);
        UserInfo existing = findByAccount(account, isPhone);
        if (existing != null) {
            throw new GuiguException(201, isPhone ? "该手机号已注册" : "该用户名已被占用");
        }

        String nickname = trimToEmpty(request.getNickname());
        if (nickname.length() > 32) {
            throw new GuiguException(201, "昵称长度不能超过 32 个字符");
        }
        if (!StringUtils.hasText(nickname)) {
            nickname = isPhone
                    ? "听友_" + account.substring(account.length() - 4)
                    : account;
        }

        UserInfo userInfo = new UserInfo();
        if (isPhone) {
            userInfo.setPhone(account);
        } else {
            userInfo.setUsername(account);
        }
        userInfo.setPassword(passwordHashService.hash(request.getPassword()));
        userInfo.setWxOpenId("web:" + UUID.randomUUID().toString().replace("-", ""));
        userInfo.setNickname(nickname);
        userInfo.setAvatarUrl("/avatars/listener-" + List.of("mint", "amber", "sky", "coral", "lilac", "teal")
                .get(java.util.concurrent.ThreadLocalRandom.current().nextInt(6)) + ".svg");
        userInfo.setIsVip(0);
        userInfo.setStatus("1");

        try {
            userInfoMapper.insert(userInfo);
        } catch (DuplicateKeyException e) {
            throw new GuiguException(201, "该账号已注册，请直接登录");
        }

        initUserAccountAsync(userInfo.getId());
        String token = issueSession(userInfo);
        return buildAuthPayload(token, userInfo, true);
    }

    public Map<String, Object> login(WebLoginRequest request) {
        if (request == null || !StringUtils.hasText(request.getAccount()) || !StringUtils.hasText(request.getPassword())) {
            throw new GuiguException(201, "请输入账号和密码");
        }
        String account = request.getAccount().trim();
        String failKey = LOGIN_FAIL_KEY_PREFIX + account.toLowerCase(Locale.ROOT);
        String failCountText = redisTemplate.opsForValue().get(failKey);
        if (failCountText != null && Integer.parseInt(failCountText) >= MAX_LOGIN_FAILS) {
            throw new GuiguException(201, "登录失败次数过多，请 15 分钟后再试");
        }

        UserInfo userInfo = findByAccount(account, passwordHashService.isPhone(account));
        if (userInfo == null || !passwordHashService.matches(request.getPassword(), userInfo.getPassword())) {
            Long attempts = redisTemplate.opsForValue().increment(failKey);
            if (attempts != null && attempts == 1L) {
                redisTemplate.expire(failKey, LOGIN_LOCK_MINUTES, TimeUnit.MINUTES);
            }
            throw new GuiguException(201, "账号或密码错误");
        }

        requireActive(userInfo);
        redisTemplate.delete(failKey);
        ensureSubject(userInfo);
        String token = issueSession(userInfo);
        return buildAuthPayload(token, userInfo, false);
    }

    public void logout(Long userId, String openId) {
        String subject = openId;
        if (!StringUtils.hasText(subject) && userId != null) {
            UserInfo userInfo = userInfoMapper.selectById(userId);
            if (userInfo != null) {
                subject = userInfo.getWxOpenId();
            }
        }
        if (StringUtils.hasText(subject)) {
            redisTemplate.delete(RedisConstant.USER_LOGIN_KEY_PREFIX + subject);
            redisTemplate.delete(RedisConstant.USER_LOGIN_REFRESH_KEY_PREFIX + subject);
        }
        if (userId != null) mcpOAuth.revokeSubject(userId);
    }

    public AuthUserVo currentUser(Long userId) {
        UserInfo userInfo = userInfoMapper.selectById(userId);
        if (userInfo == null) {
            throw new GuiguException(201, "用户不存在");
        }
        requireActive(userInfo);
        return toAuthUserVo(userInfo);
    }

    public void setUserEnabled(Long actorId, Long targetId, boolean enabled) {
        if (!roleMapper.findRoles(actorId).contains("SUPER_ADMIN")) {
            throw new GuiguException(403, "需要超级管理员权限");
        }
        if (actorId.equals(targetId) && !enabled) {
            throw new GuiguException(400, "不能停用当前管理员账号");
        }
        UserInfo target = userInfoMapper.selectById(targetId);
        if (target == null) { throw new GuiguException(404, "用户不存在"); }
        target.setStatus(enabled ? "1" : "0");
        userInfoMapper.updateById(target);
        if (!enabled) { logout(targetId, target.getWxOpenId()); }
    }

    @org.springframework.transaction.annotation.Transactional(rollbackFor = Exception.class)
    public AuthUserVo updateProfile(Long userId, String nickname, String avatarUrl, String intro,
                                    boolean heroSpecified, String heroBgUrl, String heroBgType) {
        UserInfo userInfo = userInfoMapper.selectById(userId);
        if (userInfo == null) {
            throw new GuiguException(201, "用户不存在");
        }
        if (nickname != null) {
            String cleaned = nickname.trim();
            if (cleaned.isEmpty() || cleaned.length() > 32) {
                throw new GuiguException(201, "昵称长度需在 1 到 32 个字符之间");
            }
            userInfo.setNickname(cleaned);
        }
        if (avatarUrl != null) {
            String cleanedAvatar = avatarUrl.trim();
            if (cleanedAvatar.length() > 500) {
                throw new GuiguException(201, "头像地址过长");
            }
            if (cleanedAvatar.isEmpty()) cleanedAvatar = DEFAULT_AVATAR_URL;
            if (!cleanedAvatar.equals(userInfo.getAvatarUrl())
                    && !cleanedAvatar.matches("/avatars/listener-(mint|amber|sky|coral|lilac|teal)\\.svg")
                    && !cleanedAvatar.matches("/media/tingshu/[a-zA-Z0-9._/-]+")) {
                try {
                    URI avatar = URI.create(cleanedAvatar);
                    if (!"https".equalsIgnoreCase(avatar.getScheme()) || !StringUtils.hasText(avatar.getHost())
                            || avatar.getUserInfo() != null) throw new IllegalArgumentException();
                } catch (IllegalArgumentException failure) {
                    throw new GuiguException(400, "请选择默认头像或上传有效图片");
                }
            }
            userInfo.setAvatarUrl(cleanedAvatar);
        }
        if (intro != null) {
            String cleanedIntro = intro.trim();
            if (cleanedIntro.length() > 200) {
                throw new GuiguException(201, "个人简介不能超过 200 个字符");
            }
            userInfo.setIntro(cleanedIntro);
        }
        if (heroSpecified) {
            com.peng.tingshu.common.util.HeroBackground.validate(heroBgUrl, heroBgType);
            userInfo.setHeroBgUrl(heroBgUrl);
            userInfo.setHeroBgType(heroBgType);
        }
        if (nickname != null || avatarUrl != null || intro != null || heroSpecified) {
            userInfoMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<UserInfo>()
                .eq(UserInfo::getId, userId)
                .set(nickname != null, UserInfo::getNickname, userInfo.getNickname())
                .set(avatarUrl != null, UserInfo::getAvatarUrl, userInfo.getAvatarUrl())
                .set(intro != null, UserInfo::getIntro, userInfo.getIntro())
                .set(heroSpecified, UserInfo::getHeroBgUrl, heroBgUrl)
                .set(heroSpecified, UserInfo::getHeroBgType, heroBgType));
            if (nickname != null || avatarUrl != null || intro != null) {
                if (searchNotifications != null) {
                    searchNotifications.creatorChanged(userId);
                }
            }
        }
        return toAuthUserVo(userInfo);
    }

    public Map<String, Object> changePassword(Long userId, PasswordUpdateRequest request) {
        if (request == null) {
            throw new GuiguException(201, "修改密码参数不能为空");
        }
        UserInfo userInfo = userInfoMapper.selectById(userId);
        if (userInfo == null) {
            throw new GuiguException(201, "用户不存在");
        }
        if (StringUtils.hasText(userInfo.getPassword())) {
            if (!passwordHashService.matches(request.getCurrentPassword(), userInfo.getPassword())) {
                throw new GuiguException(201, "当前密码不正确");
            }
        }
        passwordHashService.validatePasswordStrength(request.getNewPassword());
        if (StringUtils.hasText(request.getConfirmPassword())
                && !request.getNewPassword().equals(request.getConfirmPassword())) {
            throw new GuiguException(201, "两次输入的新密码不一致");
        }
        userInfo.setPassword(passwordHashService.hash(request.getNewPassword()));
        userInfoMapper.updateById(userInfo);
        ensureSubject(userInfo);
        mcpOAuth.revokeSubject(userId);
        String token = issueSession(userInfo);
        return buildAuthPayload(token, userInfo, false);
    }

    public List<OAuthProviderStatusVo> listOAuthProviders() {
        boolean wechatReady = oauthProperties.isWechatConfigured();
        boolean qqReady = oauthProperties.isQqConfigured();
        return List.of(
                new OAuthProviderStatusVo(
                        "wechat",
                        "微信扫码登录",
                        wechatReady,
                        wechatReady ? "点击跳转微信开放平台官方扫码授权" : "需配置 WECHAT_WEB_APP_ID / WECHAT_WEB_APP_SECRET / WECHAT_WEB_REDIRECT_URI"),
                new OAuthProviderStatusVo(
                        "qq",
                        "QQ 扫码登录",
                        qqReady,
                        qqReady ? "点击跳转 QQ 互联官方扫码授权" : "需配置 QQ_WEB_APP_ID / QQ_WEB_APP_KEY / QQ_WEB_REDIRECT_URI")
        );
    }

    public Map<String, Object> buildOAuthAuthorizeUrl(String rawProvider) {
        String provider = normalizeProvider(rawProvider);
        String state = UUID.randomUUID().toString().replace("-", "");
        String authorizeUrl;
        if ("wechat".equals(provider)) {
            if (!oauthProperties.isWechatConfigured()) {
                throw new GuiguException(201, "微信开放平台网站应用尚未配置，无法生成扫码授权链接");
            }
            WebOAuthProperties.Wechat cfg = oauthProperties.getWechat();
            authorizeUrl = "https://open.weixin.qq.com/connect/qrconnect"
                    + "?appid=" + encode(cfg.getAppId())
                    + "&redirect_uri=" + encode(cfg.getRedirectUri())
                    + "&response_type=code&scope=snsapi_login"
                    + "&state=" + state
                    + "#wechat_redirect";
        } else {
            if (!oauthProperties.isQqConfigured()) {
                throw new GuiguException(201, "QQ 互联网站应用尚未配置，无法生成扫码授权链接");
            }
            WebOAuthProperties.Qq cfg = oauthProperties.getQq();
            authorizeUrl = "https://graph.qq.com/oauth2.0/authorize"
                    + "?response_type=code"
                    + "&client_id=" + encode(cfg.getAppId())
                    + "&redirect_uri=" + encode(cfg.getRedirectUri())
                    + "&state=" + state
                    + "&scope=get_user_info";
        }
        redisTemplate.opsForValue().set(OAUTH_STATE_KEY_PREFIX + state, provider, OAUTH_STATE_TTL_SECONDS, TimeUnit.SECONDS);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("provider", provider);
        result.put("authorizeUrl", authorizeUrl);
        result.put("state", state);
        result.put("expireSeconds", OAUTH_STATE_TTL_SECONDS);
        return result;
    }

    public Map<String, Object> handleOAuthCallback(String rawProvider, OAuthCallbackRequest request) {
        String provider = normalizeProvider(rawProvider);
        if (request == null || !StringUtils.hasText(request.getCode()) || !StringUtils.hasText(request.getState())) {
            throw new GuiguException(201, "缺少扫码授权回调参数");
        }
        String expectedProvider = redisTemplate.opsForValue().getAndDelete(OAUTH_STATE_KEY_PREFIX + request.getState().trim());
        if (!provider.equals(expectedProvider)) {
            throw new GuiguException(201, "授权 state 无效或已过期，请重新扫码");
        }

        OAuthProfile profile = "wechat".equals(provider)
                ? fetchWechatProfile(request.getCode().trim())
                : fetchQqProfile(request.getCode().trim());

        UserOAuthBinding binding = oauthBindingMapper.selectOne(new LambdaQueryWrapper<UserOAuthBinding>()
                .eq(UserOAuthBinding::getProvider, provider)
                .eq(UserOAuthBinding::getOpenId, profile.openId()));

        boolean newlyCreated = false;
        UserInfo userInfo;
        if (binding != null) {
            userInfo = userInfoMapper.selectById(binding.getUserId());
            if (userInfo == null) {
                throw new GuiguException(201, "关联账号不存在");
            }
        } else {
            userInfo = new UserInfo();
            userInfo.setWxOpenId(provider + ":" + profile.openId());
            userInfo.setNickname(StringUtils.hasText(profile.nickname())
                    ? truncate(profile.nickname(), 32)
                    : ("wechat".equals(provider) ? "微信听友_" : "QQ听友_") + UUID.randomUUID().toString().substring(0, 6));
            userInfo.setAvatarUrl(StringUtils.hasText(profile.avatarUrl())
                    ? truncate(profile.avatarUrl().trim(), 500) : DEFAULT_AVATAR_URL);
            userInfo.setIsVip(0);
            userInfo.setStatus("1");
            userInfoMapper.insert(userInfo);
            newlyCreated = true;

            UserOAuthBinding created = new UserOAuthBinding();
            created.setUserId(userInfo.getId());
            created.setProvider(provider);
            created.setOpenId(profile.openId());
            created.setUnionId(profile.unionId());
            created.setNickname(truncate(trimToEmpty(profile.nickname()), 100));
            created.setAvatarUrl(truncate(trimToEmpty(profile.avatarUrl()), 500));
            oauthBindingMapper.insert(created);
            initUserAccountAsync(userInfo.getId());
        }

        ensureSubject(userInfo);
        String token = issueSession(userInfo);
        return buildAuthPayload(token, userInfo, newlyCreated);
    }

    private OAuthProfile fetchWechatProfile(String code) {
        if (!oauthProperties.isWechatConfigured()) {
            throw new GuiguException(201, "微信开放平台网站应用尚未配置");
        }
        WebOAuthProperties.Wechat cfg = oauthProperties.getWechat();
        String tokenUrl = "https://api.weixin.qq.com/sns/oauth2/access_token"
                + "?appid=" + encode(cfg.getAppId())
                + "&secret=" + encode(cfg.getAppSecret())
                + "&code=" + encode(code)
                + "&grant_type=authorization_code";
        JSONObject tokenJson = JSON.parseObject(httpGet(tokenUrl));
        if (tokenJson == null || !StringUtils.hasText(tokenJson.getString("openid"))
                || !StringUtils.hasText(tokenJson.getString("access_token"))) {
            throw new GuiguException(201, "微信扫码授权换取令牌失败");
        }
        String openId = tokenJson.getString("openid");
        String accessToken = tokenJson.getString("access_token");
        String unionId = tokenJson.getString("unionid");
        String nickname = "";
        String avatar = "";
        try {
            String userUrl = "https://api.weixin.qq.com/sns/userinfo?access_token="
                    + encode(accessToken) + "&openid=" + encode(openId) + "&lang=zh_CN";
            JSONObject userJson = JSON.parseObject(httpGet(userUrl));
            if (userJson != null) {
                nickname = trimToEmpty(userJson.getString("nickname"));
                avatar = trimToEmpty(userJson.getString("headimgurl"));
                if (!StringUtils.hasText(unionId)) {
                    unionId = userJson.getString("unionid");
                }
            }
        } catch (Exception e) {
            log.warn("微信用户信息拉取失败，使用默认资料继续登录");
        }
        return new OAuthProfile(openId, unionId, nickname, avatar);
    }

    private OAuthProfile fetchQqProfile(String code) {
        if (!oauthProperties.isQqConfigured()) {
            throw new GuiguException(201, "QQ 互联网站应用尚未配置");
        }
        WebOAuthProperties.Qq cfg = oauthProperties.getQq();
        String tokenUrl = "https://graph.qq.com/oauth2.0/token"
                + "?grant_type=authorization_code"
                + "&client_id=" + encode(cfg.getAppId())
                + "&client_secret=" + encode(cfg.getAppKey())
                + "&code=" + encode(code)
                + "&redirect_uri=" + encode(cfg.getRedirectUri())
                + "&fmt=json";
        JSONObject tokenJson = JSON.parseObject(httpGet(tokenUrl));
        if (tokenJson == null || !StringUtils.hasText(tokenJson.getString("access_token"))) {
            throw new GuiguException(201, "QQ 扫码授权换取令牌失败");
        }
        String accessToken = tokenJson.getString("access_token");
        String meBody = httpGet("https://graph.qq.com/oauth2.0/me?access_token=" + encode(accessToken) + "&fmt=json");
        JSONObject meJson = parseJsonOrJsonp(meBody);
        if (meJson == null || !StringUtils.hasText(meJson.getString("openid"))) {
            throw new GuiguException(201, "QQ 扫码获取用户标识失败");
        }
        String openId = meJson.getString("openid");
        String unionId = meJson.getString("unionid");
        String nickname = "";
        String avatar = "";
        try {
            String infoUrl = "https://graph.qq.com/user/get_user_info"
                    + "?access_token=" + encode(accessToken)
                    + "&oauth_consumer_key=" + encode(cfg.getAppId())
                    + "&openid=" + encode(openId);
            JSONObject infoJson = JSON.parseObject(httpGet(infoUrl));
            if (infoJson != null && infoJson.getIntValue("ret") == 0) {
                nickname = trimToEmpty(infoJson.getString("nickname"));
                avatar = StringUtils.hasText(infoJson.getString("figureurl_qq_2"))
                        ? infoJson.getString("figureurl_qq_2")
                        : trimToEmpty(infoJson.getString("figureurl_qq_1"));
            }
        } catch (Exception e) {
            log.warn("QQ 用户信息拉取失败，使用默认资料继续登录");
        }
        return new OAuthProfile(openId, unionId, nickname, avatar);
    }

    private UserInfo findByAccount(String account, boolean isPhone) {
        LambdaQueryWrapper<UserInfo> wrapper = new LambdaQueryWrapper<>();
        if (isPhone) {
            wrapper.eq(UserInfo::getPhone, account);
        } else {
            wrapper.eq(UserInfo::getUsername, account);
        }
        return userInfoMapper.selectOne(wrapper);
    }

    private void ensureSubject(UserInfo userInfo) {
        if (!StringUtils.hasText(userInfo.getWxOpenId())) {
            userInfo.setWxOpenId("web:" + UUID.randomUUID().toString().replace("-", ""));
            userInfoMapper.updateById(userInfo);
        }
    }

    private String issueSession(UserInfo userInfo) {
        requireActive(userInfo);
        String subject = userInfo.getWxOpenId();
        JSONObject claims = new JSONObject();
        claims.put("id", userInfo.getId());
        claims.put("openId", subject);
        claims.put("jti", UUID.randomUUID().toString());
        Jwt jwt = JwtHelper.encode(JSONObject.toJSONString(claims), rsaSigner);
        String token = jwt.getEncoded();
        redisTemplate.opsForValue().set(RedisConstant.USER_LOGIN_KEY_PREFIX + subject, token, 20, TimeUnit.DAYS);
        redisTemplate.opsForValue().set(RedisConstant.USER_LOGIN_REFRESH_KEY_PREFIX + subject, token, 180, TimeUnit.DAYS);
        MDC.put("userId", String.valueOf(userInfo.getId()));
        return token;
    }

    private void initUserAccountAsync(Long userId) {
        try {
            rabbitService.sendMessage(MqConst.EXCHANGE_USER, MqConst.ROUTING_USER_REGISTER, String.valueOf(userId));
        } catch (Exception e) {
            log.warn("发送初始化账户余额消息失败, userId={}", userId, e);
        }
    }

    private Map<String, Object> buildAuthPayload(String token, UserInfo userInfo, boolean newlyCreated) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("token", token);
        payload.put("user", toAuthUserVo(userInfo));
        payload.put("newlyCreated", newlyCreated);
        return payload;
    }

    private AuthUserVo toAuthUserVo(UserInfo userInfo) {
        AuthUserVo vo = new AuthUserVo();
        vo.setId(userInfo.getId());
        vo.setUsername(userInfo.getUsername());
        vo.setPhoneMasked(maskPhone(userInfo.getPhone()));
        vo.setNickname(userInfo.getNickname());
        vo.setAvatarUrl(StringUtils.hasText(userInfo.getAvatarUrl()) ? userInfo.getAvatarUrl() : DEFAULT_AVATAR_URL);
        vo.setIntro(userInfo.getIntro());
        vo.setHeroBgUrl(userInfo.getHeroBgUrl());
        vo.setHeroBgType(userInfo.getHeroBgType());
        vo.setIsVip(userInfo.getIsVip());
        vo.setVipExpireTime(userInfo.getVipExpireTime());
        vo.setHasPassword(StringUtils.hasText(userInfo.getPassword()));
        List<UserOAuthBinding> bindings = oauthBindingMapper.selectList(
                new LambdaQueryWrapper<UserOAuthBinding>().eq(UserOAuthBinding::getUserId, userInfo.getId()));
        vo.setBoundProviders(bindings.stream().map(UserOAuthBinding::getProvider).distinct().toList());
        List<String> roles = new ArrayList<>();
        roles.add("USER");
        roles.addAll(roleMapper.findRoles(userInfo.getId()));
        vo.setRoles(roles.stream().distinct().toList());
        return vo;
    }

    private void requireActive(UserInfo userInfo) {
        if (!"1".equals(userInfo.getStatus())) {
            throw new GuiguException(403, "账号已停用");
        }
    }

    private String normalizeProvider(String rawProvider) {
        if (rawProvider == null) {
            throw new GuiguException(201, "不支持的第三方登录方式");
        }
        String normalized = rawProvider.trim().toLowerCase(Locale.ROOT);
        if (!"wechat".equals(normalized) && !"qq".equals(normalized)) {
            throw new GuiguException(201, "仅支持 wechat 或 qq 扫码登录");
        }
        return normalized;
    }

    private String httpGet(String url) {
        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(15))
                    .GET()
                    .build();
            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() / 100 != 2) {
                throw new GuiguException(201, "第三方授权服务响应异常");
            }
            return resp.body();
        } catch (GuiguException e) {
            throw e;
        } catch (Exception e) {
            log.warn("调用第三方 OAuth 接口失败", e);
            throw new GuiguException(201, "连接第三方授权服务失败");
        }
    }

    private JSONObject parseJsonOrJsonp(String text) {
        if (!StringUtils.hasText(text)) {
            return null;
        }
        String trimmed = text.trim();
        if (trimmed.startsWith("callback(") && trimmed.contains(")")) {
            int start = trimmed.indexOf('{');
            int end = trimmed.lastIndexOf('}');
            if (start >= 0 && end > start) {
                trimmed = trimmed.substring(start, end + 1);
            }
        }
        return JSON.parseObject(trimmed);
    }

    private String maskPhone(String phone) {
        if (!StringUtils.hasText(phone) || phone.length() < 7) {
            return null;
        }
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    private String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }

    private record OAuthProfile(String openId, String unionId, String nickname, String avatarUrl) {
    }
}
