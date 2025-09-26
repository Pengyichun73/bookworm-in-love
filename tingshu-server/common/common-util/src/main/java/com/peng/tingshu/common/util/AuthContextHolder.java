package com.peng.tingshu.common.util;

/**
 * 获取当前用户信息帮助类
 */
public class AuthContextHolder {


    private static ThreadLocal<Long> userId = new ThreadLocal<Long>();
    private static ThreadLocal<String> username = new ThreadLocal<String>();
    private static ThreadLocal<String> openId = new ThreadLocal<String>();


    public static void setUserId(Long _userId) {
        userId.set(_userId);
    }

    public static Long getUserId() {
        return userId.get();
    }

    public static void removeUserId() {
        userId.remove();
    }

    public static void setUsername(String _username) {
        username.set(_username);
    }

    public static String getUsername() {
        return username.get();
    }

    public static void removeUsername() {
        username.remove();
    }


    public static void setOpenId(String _openId) {
        openId.set(_openId);
    }

    public static String getOpenId() {
        return openId.get();
    }

    public static void removeOpenId() {
        openId.remove();
    }


}
