package com.peng.tingshu.ai.service;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import lombok.Data;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

@Service
public class ChatSessionService {

    private static final String SESSION_PREFIX = "ai:session:";
    private static final int MAX_TURNS = 6;
    private static final Duration TTL = Duration.ofMinutes(30);

    private final StringRedisTemplate redisTemplate;

    public ChatSessionService(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    public SessionState load(String sessionId) {
        String key = SESSION_PREFIX + sessionId;
        String value = redisTemplate.opsForValue().get(key);
        if (value == null) {
            return new SessionState();
        }
        try {
            return JSON.parseObject(value, SessionState.class);
        } catch (Exception e) {
            return new SessionState();
        }
    }

    public void save(String sessionId, SessionState state) {
        if (state.getTurns() != null && state.getTurns().size() > MAX_TURNS) {
            state.setTurns(new ArrayList<>(state.getTurns().subList(state.getTurns().size() - MAX_TURNS, state.getTurns().size())));
        }
        redisTemplate.opsForValue().set(SESSION_PREFIX + sessionId, JSON.toJSONString(state), TTL);
    }

    public boolean allow(Long userId, String ip, int userPerHour, int ipPerHour) {
        String userKey = "ai:rate:user:" + (userId == null ? ip : userId);
        String ipKey = "ai:rate:ip:" + ip;
        Long userCount = redisTemplate.opsForValue().increment(userKey);
        if (userCount != null && userCount == 1L) {
            redisTemplate.expire(userKey, Duration.ofHours(1));
        }
        Long ipCount = redisTemplate.opsForValue().increment(ipKey);
        if (ipCount != null && ipCount == 1L) {
            redisTemplate.expire(ipKey, Duration.ofHours(1));
        }
        return (userCount == null || userCount <= userPerHour) && (ipCount == null || ipCount <= ipPerHour);
    }

    @Data
    public static class SessionState {
        private List<Turn> turns = new ArrayList<>();
        private JSONObject slots = new JSONObject();
    }

    @Data
    public static class Turn {
        private String question;
        private String answer;

        public Turn() {
        }

        public Turn(String question, String answer) {
            this.question = question;
            this.answer = answer;
        }
    }
}
