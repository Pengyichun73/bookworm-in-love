package org.peng.cache.utils;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.peng.cache.exception.GuiguException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * @author love_ovo
 * @ClassName Jsons.java
 * @createTime 2025年07月14日 15:40:00
 */
public class Jsons {

    static Logger logger = LoggerFactory.getLogger(Jsons.class);
    static final ObjectMapper objectMapper = new ObjectMapper();

    // 构建一个 判断是否为空的正则表达式 集合用于判断 字符串是否为空
    public static List<String> getAllRegexRules() {
        ArrayList<String> list = new ArrayList<>();
        list.add("^null$");
        list.add("^\\[\\]$");
        list.add("^\\{\\}$");
        return list;
    }

    // 将 字符串 与 正则表达式进行匹配
    public static Boolean isMath(String compareContent, String regexRule) {
        return Pattern.matches(regexRule, compareContent);
    }

    /**
     * 序列化操作(接的是对象--->返回的是字符串)
     */
    public static String objToStr(Object content) {
        try {
            String resultStr = objectMapper.writeValueAsString(content);
            return resultStr;
        } catch (JsonProcessingException e) {
            logger.error("对象：{}序列化成字符串失败，原因是{}", content, e.getMessage());
            throw new GuiguException(201, "数据在转换期间出现了序列化异常");
        }
    }

    /**
     * 反序列化操作(接的是字符串--->返回的是对象【指定的类型】)
     * 不带泛型
     */
    public static <T> T strToObj(String content, Class<T> tClass) {
        try {
            T t = objectMapper.readValue(content, tClass);
            return t;
        } catch (JsonProcessingException e) {
            logger.error("字符串：{}反序列化成对象失败，原因是{}", content, e.getOriginalMessage());
            throw new GuiguException(201, "数据在转换期间出现了序列化异常");
        }
    }

    /**
     * 反序列化操作(接的是字符串--->返回的是对象【指定的类型】)
     * 带泛型
     */
    public static <T> T strToObj(String content, TypeReference<T> tClass) {
        try {
            T t = objectMapper.readValue(content, tClass);
            return t;
        } catch (JsonProcessingException e) {
            logger.error("字符串：{}反序列化成对象失败，原因是{}", content, e.getOriginalMessage());
            throw new GuiguException(201, "数据在转换期间出现了序列化异常");
        }
    }
}
