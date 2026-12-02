package org.peng.cache.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import org.peng.cache.constant.CacheAbleConstant;
import org.peng.cache.service.CacheOpsService;
import org.peng.cache.utils.Jsons;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * @author love_ovo
 * @ClassName CacheOpsServiceImpl.java
 * @createTime 2025年07月14日 15:50:00
 */
//@Service
public class CacheOpsServiceImpl implements CacheOpsService {
    @Autowired
    private StringRedisTemplate redisTemplate;

    @Override
    public void saveDataToCache(String cacheKey, Object object) {
        // 1.将对象序列化成字符串
        String resultStr = Jsons.objToStr(object);

        long ttl = CacheAbleConstant.HAS_DATA_TTL;
        List<String> allRegexRules = Jsons.getAllRegexRules();
        for (String regexRule : allRegexRules) {
            if(Jsons.isMath(resultStr, regexRule)){
                ttl = CacheAbleConstant.NO_DATA_TTL;
                break;
            }
        }
        // 2.将字符串保存到缓存中
        redisTemplate.opsForValue().set(cacheKey, resultStr, ttl, TimeUnit.SECONDS);

    }

    @Override
    public <T> T getDataFromCache(String cacheKey, Class<T> clazz) {
        // 1.从缓存中获取数据
        // 2.将获取的数据反序列化成指定类型的对象
        // 3.返回指定类型的对象
        String resultStr = redisTemplate.opsForValue().get(cacheKey);
        if(StringUtils.isEmpty(resultStr)){
            return null;
        }
        return Jsons.strToObj(resultStr, clazz);
    }

    @Override
    public <T> T getDataFromCache(String cacheKey, TypeReference<T> tTypeReference) {
        // 1.从缓存中获取数据
        // 2.将获取的数据反序列化成指定类型的对象
        // 3.返回指定类型的对象
        String resultStr = redisTemplate.opsForValue().get(cacheKey);
        if(StringUtils.isEmpty(resultStr)){
            return null;
        }
        return Jsons.strToObj(resultStr, tTypeReference);
    }
}
