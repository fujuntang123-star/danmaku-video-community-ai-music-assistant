package com.ligg.utils;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * MD5 摘要工具。
 * 保留原项目的方法，供注册、登录和修改密码等业务调用。
 */
public class Md5Util {

    // 十六进制字符表：用于把摘要字节转换成字符串
    protected static char[] hexDigits = {
            '0', '1', '2', '3', '4', '5', '6', '7',
            '8', '9', 'a', 'b', 'c', 'd', 'e', 'f'
    };

    // 沿用原项目：由工具类共享一个摘要计算对象
    protected static MessageDigest messagedigest = null;

    // 类初始化时创建 MD5 摘要对象
    static {
        try {
            messagedigest = MessageDigest.getInstance("MD5");
        } catch (NoSuchAlgorithmException e) {
            System.err.println(
                    Md5Util.class.getName() + " 初始化失败，不支持 MD5"
            );
            e.printStackTrace();
        }
    }

    /**
     * 计算字符串的 MD5 摘要。
     * 字符串转字节的方式沿用原项目。
     */
    public static String getMD5String(String s) {
        return getMD5String(s.getBytes());
    }

    /**
     * 将输入密码的摘要与已保存的摘要进行比较。
     */
    public static boolean checkPassword(
            String password,
            String md5PwdStr
    ) {
        String result = getMD5String(password);
        return result.equals(md5PwdStr);
    }

    /**
     * 计算字节数组的 MD5 摘要。
     * 增加同步，保护共享对象的一次完整计算过程。
     */
    public static synchronized String getMD5String(byte[] bytes) {
        // 将本次输入的数据交给摘要对象
        messagedigest.update(bytes);

        // 完成摘要计算，再转换成十六进制字符串
        return bufferToHex(messagedigest.digest());
    }

    /**
     * 将整个字节数组转换成十六进制字符串。
     */
    private static String bufferToHex(byte[] bytes) {
        return bufferToHex(bytes, 0, bytes.length);
    }

    /**
     * 将字节数组中指定范围的内容转换成十六进制字符串。
     */
    private static String bufferToHex(
            byte[] bytes,
            int start,
            int length
    ) {
        // 每个字节需要两个十六进制字符表示
        StringBuffer buffer = new StringBuffer(2 * length);
        int end = start + length;

        for (int i = start; i < end; i++) {
            appendHexPair(bytes[i], buffer);
        }

        return buffer.toString();
    }

    /**
     * 把一个字节拆成高四位和低四位，
     * 分别转换成十六进制字符并追加到结果中。
     */
    private static void appendHexPair(
            byte value,
            StringBuffer buffer
    ) {
        char high = hexDigits[(value & 0xf0) >> 4];
        char low = hexDigits[value & 0x0f];

        buffer.append(high);
        buffer.append(low);
    }
}