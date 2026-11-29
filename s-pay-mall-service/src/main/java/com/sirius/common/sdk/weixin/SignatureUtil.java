package com.sirius.common.sdk.weixin;


import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * 微信公众号签名校验工具（纯算法，无状态）。
 * 口径：token/timestamp/nonce 三参数字典序排序拼接后 SHA-1，
 * 与微信传来的 signature（大写十六进制）比对，一致即请求可信。
 */
public class SignatureUtil {

    /**
     * 验证签名。
     *
     * @param token     与微信公众平台约定的一致口令（不出网）
     * @param signature 微信计算的签名（大写 HEX）
     * @param timestamp 时间戳
     * @param nonce     随机数
     * @return true=签名匹配，请求来自微信
     */
    public static boolean check(String token, String signature, String timestamp, String nonce) {
        // 1. 三参数字典序排序（微信官方算法约定，不是自定义）
        String[] arr = new String[]{token, timestamp, nonce};
        sort(arr);
        // 2. 拼接后 SHA-1
        StringBuilder content = new StringBuilder();
        for (String s : arr) {
            content.append(s);
        }
        MessageDigest md;
        String tmpStr = null;
        try {
            md = MessageDigest.getInstance("SHA-1");
            byte[] digest = md.digest(content.toString().getBytes());
            tmpStr = byteToStr(digest);
        } catch (NoSuchAlgorithmException e) {
            e.printStackTrace();
        }
        // 3. 与微信的 signature 比对
        return tmpStr != null && tmpStr.equals(signature.toUpperCase());
    }


    /**
     * 字节数组转大写十六进制字符串
     */
    private static String byteToStr(byte[] byteArray) {
        StringBuilder strDigest = new StringBuilder();
        for (byte b : byteArray) {
            strDigest.append(byteToHexStr(b));
        }
        return strDigest.toString();
    }

    /**
     * 单字节转两位十六进制（查表法，避免 String.format 的开销与大小写歧义）
     */
    private static String byteToHexStr(byte mByte) {
        char[] Digit = {'0', '1', '2', '3', '4', '5', '6', '7', '8', '9', 'A', 'B', 'C', 'D', 'E', 'F'};
        char[] tempArr = new char[2];
        tempArr[0] = Digit[(mByte >>> 4) & 0X0F];
        tempArr[1] = Digit[mByte & 0X0F];
        return new String(tempArr);
    }

    /**
     * 冒泡字典序排序（3个元素，性能无关紧要，清晰优先）
     */
    private static void sort(String[] str) {
        for (int i = 0; i < str.length - 1; i++) {
            for (int j = i + 1; j < str.length; j++) {
                if (str[j].compareTo(str[i]) < 0) {
                    String temp = str[i];
                    str[i] = str[j];
                    str[j] = temp;
                }
            }
        }
    }
}
