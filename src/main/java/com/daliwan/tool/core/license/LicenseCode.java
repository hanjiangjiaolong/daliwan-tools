package com.daliwan.tool.core.license;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

/**
 * 注册码算法：机器码做两遍 MD5，结果就是注册码。
 *
 * <p>机器码是 32 位十六进制（见 {@link MachineFingerprint}），注册码同样 32 位十六进制，
 * 显示和输入时都按 4 组 8 位加连字符，例如 {@code F52F9E2B-1670724A-7E7E00FF-6B9D7006}。
 * 用户从别处复制粘贴时带不带连字符、大小写、空格都不影响校验，进校验前统一规整。
 *
 * <p>第一遍取小写十六进制、第二遍取大写：算法固定，换实现（比如给客户做的离线生成脚本）
 * 必须严格照着这个顺序，否则同一台机器算出来的码对不上。
 *
 * <p>这是「设备绑定 + 离线校验」的轻量方案，不是密码学意义上的签名：
 * 知道机器码和算法的人可以自行生成注册码。它的作用是防止随意复制安装包到别的机器使用，
 * 不是防破解。真要更强，需要换成带私钥签名的授权文件。
 */
public final class LicenseCode {

    /** 机器码、注册码都是 32 位十六进制。 */
    public static final int CODE_LENGTH = 32;

    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private LicenseCode() {
    }

    /**
     * 规整机器码：去掉连字符、空格等非十六进制字符并转大写。
     *
     * @return 32 位大写十六进制；长度不对或含非法字符时返回 {@code null}
     */
    public static String normalizeMachineCode(String input) {
        String normalized = normalize(input);
        return normalized == null ? null : normalized;
    }

    /** 规整用户输入的注册码，规则同机器码。 */
    public static String normalizeCode(String input) {
        return normalize(input);
    }

    /** 把 32 位码按 4 组 8 位排版；输入不合法时原样返回。 */
    public static String format(String code) {
        String normalized = normalize(code);
        if (normalized == null) {
            return code == null ? "" : code.trim();
        }
        StringBuilder formatted = new StringBuilder(CODE_LENGTH + 3);
        for (int i = 0; i < CODE_LENGTH; i += 8) {
            if (i > 0) {
                formatted.append('-');
            }
            formatted.append(normalized, i, i + 8);
        }
        return formatted.toString();
    }

    /**
     * 由机器码算注册码。
     *
     * @param machineCode 机器码，可带连字符
     * @return 32 位大写注册码；机器码不合法时返回 {@code null}
     */
    public static String forMachine(String machineCode) {
        String normalized = normalize(machineCode);
        if (normalized == null) {
            return null;
        }
        String first = md5Hex(normalized.getBytes(StandardCharsets.US_ASCII));
        return md5Hex(first.getBytes(StandardCharsets.US_ASCII)).toUpperCase(Locale.ROOT);
    }

    /** 判断注册码是否属于这台机器；输入格式不对一律算不匹配。 */
    public static boolean isValidFor(String code, String machineCode) {
        String expected = forMachine(machineCode);
        String actual = normalize(code);
        return expected != null && expected.equals(actual);
    }

    /** 32 位十六进制 MD5，小写。 */
    static String md5Hex(byte[] data) {
        try {
            byte[] digest = MessageDigest.getInstance("MD5").digest(data);
            char[] out = new char[digest.length * 2];
            for (int i = 0; i < digest.length; i++) {
                int value = digest[i] & 0xFF;
                out[i * 2] = HEX[value >>> 4];
                out[i * 2 + 1] = HEX[value & 0x0F];
            }
            return new String(out);
        } catch (NoSuchAlgorithmException e) {
            // 所有 JRE 都必须带 MD5；真缺了属于运行环境损坏，直接暴露出来
            throw new IllegalStateException("缺少 MD5 算法", e);
        }
    }

    private static String normalize(String input) {
        if (input == null) {
            return null;
        }
        StringBuilder cleaned = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (isHex(c)) {
                cleaned.append(Character.toUpperCase(c));
            } else if (c == '-' || Character.isWhitespace(c) || c == '－') {
                // 允许从聊天工具里粘过来的连字符、空格和全角减号
                continue;
            } else {
                return null;
            }
        }
        return cleaned.length() == CODE_LENGTH ? cleaned.toString() : null;
    }

    private static boolean isHex(char c) {
        return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
    }
}
