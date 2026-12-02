package com.huzhongiui.util;

import cn.hutool.crypto.SecureUtil;
import cn.hutool.crypto.symmetric.SymmetricAlgorithm;
import cn.hutool.crypto.symmetric.SymmetricCrypto;

public class EncryptAndDecryptUtils {
    //“686868hzk” 是我自定义的密钥，这里仅作演示使用，实际业务中，这个密钥要以安全的方式存储；
    private static String KeyRSA = "686868hzk";


    public static String encrypt(String value) {
        //这里特别注意一下，对称加密是根据密钥进行加密和解密的，加密和解密的密钥是相同的，一旦泄漏，就无秘密可言，
        byte[] key = SecureUtil.generateKey(SymmetricAlgorithm.DES.getValue(), KeyRSA.getBytes()).getEncoded();
        SymmetricCrypto aes = new SymmetricCrypto(SymmetricAlgorithm.DES, key);
        String encryptValue = aes.encryptBase64(value);
        return encryptValue;
    }

    public static String decrypt(String value) {
        //这里特别注意一下，对称加密是根据密钥进行加密和解密的，加密和解密的密钥是相同的，一旦泄漏，就无秘密可言，
        byte[] key = SecureUtil.generateKey(SymmetricAlgorithm.DES.getValue(), KeyRSA.getBytes()).getEncoded();
        SymmetricCrypto aes = new SymmetricCrypto(SymmetricAlgorithm.DES, key);
        String decryptStr = aes.decryptStr(value);
        return decryptStr;
    }

    public static String secret(String value, Integer start, Integer limit) {
        //如果有特殊需要，还可以定义其他用于代替敏感数据的字符，一般情况下，使用的是“*”
        char[] chars = value.toCharArray();
        for (int i = start; i < start + limit; i++) {
            chars[i] = '*';
        }
        return String.valueOf(chars);
    }
}
