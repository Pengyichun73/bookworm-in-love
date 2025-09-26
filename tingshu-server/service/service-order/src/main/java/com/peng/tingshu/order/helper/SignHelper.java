package com.peng.tingshu.order.helper;

import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.result.ResultCodeEnum;
import com.peng.tingshu.common.util.MD5;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;

import java.util.Date;
import java.util.Map;
import java.util.TreeMap;

@Slf4j
public class SignHelper {

    private static String signKey = "peng123";
    /**
     * 验签方法
     * @param parameterMap
     */
    public static void checkSign(Map<String, Object> parameterMap){
        //校验签名时间
        Long remoteTimestamp = (Long)parameterMap.get("timestamp");
        if(StringUtils.isEmpty(remoteTimestamp)){
            throw new GuiguException(ResultCodeEnum.SIGN_ERROR);
        }
        long currentTimestamp = getTimestamp();
        if (Math.abs(currentTimestamp - remoteTimestamp) > 500000) {
            log.error("签名已过期，服务器当前时间:{}", currentTimestamp);
            throw new GuiguException(ResultCodeEnum.SIGN_OVERDUE);
        }

        //校验签名
        String signRemote = (String)parameterMap.get("sign");

        String signLocal = getSign(parameterMap);
        if(StringUtils.isEmpty(signRemote)){
            throw new GuiguException(ResultCodeEnum.SIGN_ERROR);
        }

        if(!signRemote.equals(signLocal)){
            throw new GuiguException(ResultCodeEnum.SIGN_ERROR);
        }
    }

    /**
     * 请求数据获取签名
     * @param parameterMap
     * @return
     */
    public static String getSign(Map<String, Object> parameterMap) {
        // 1.移除签名参数（避免循环依赖）
        parameterMap.remove("sign");

        // 2.参数排序（确保签名一致性）
        TreeMap<String, Object> sorted = new TreeMap<>(parameterMap);
        StringBuilder str = new StringBuilder();

        // 3.拼接参数值（格式：value1|value2|...）
        for (Map.Entry<String, Object> param : sorted.entrySet()) {
            str.append(param.getValue()).append("|");
        }

        // 4.追加签名密钥
        str.append(signKey);
        log.info("加密前：{}", str.toString());

        // 5.MD5加密生成最终签名
        String md5Str = MD5.encrypt(str.toString());
        log.info("加密后：{}", md5Str);
        return md5Str;
    }

    /**
     * 获取时间戳
     * @return
     */
    public static long getTimestamp() {
        return new Date().getTime();
    }

}
