package com.daliwan.tool.core.license;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 本机指纹：把几项不容易变的系统标识拼起来，再取 MD5 作为机器码。
 *
 * <p>主标识是注册表里的 {@code MachineGuid}（Windows 安装时生成）；
 * 再叠上系统盘卷序列号，避免单改 MachineGuid 就换一台「新机器」。
 * 两者都取不到时退回计算机名 + 用户名，至少保证程序能跑、能生成一个码。
 *
 * <p>整条外部命令最多等 2 秒：机器码在启动时要算一次，不能被 WMI/reg 卡住。
 * 任一项读取失败都只是少一段材料，不影响程序启动。
 *
 * <p>结果在进程内缓存，一次运行不会反复起子进程。
 */
public final class MachineFingerprint {

    /** reg 查询的超时，毫秒。 */
    private static final long TIMEOUT_MILLIS = 2000;

    /** 卷序列号：英文与中文 vol 输出里都是 XXXX-XXXX。 */
    private static final Pattern VOLUME_SERIAL =
            Pattern.compile("([0-9A-Fa-f]{4})-([0-9A-Fa-f]{4})");

    private static volatile String cached;

    private MachineFingerprint() {
    }

    /** 32 位大写十六进制的机器码。 */
    public static String machineCode() {
        String value = cached;
        if (value == null) {
            synchronized (MachineFingerprint.class) {
                value = cached;
                if (value == null) {
                    value = compute();
                    cached = value;
                }
            }
        }
        return value;
    }

    /** 排版后的机器码，4 组 8 位，给用户抄写用。 */
    public static String formattedMachineCode() {
        return LicenseCode.format(machineCode());
    }

    private static String compute() {
        String machineGuid = queryRegistry(
                "HKLM\\SOFTWARE\\Microsoft\\Cryptography", "MachineGuid");
        String volumeSerial = queryVolumeSerial();

        StringBuilder raw = new StringBuilder();
        raw.append("guid=").append(machineGuid);
        raw.append(";vol=").append(volumeSerial);
        if (machineGuid.isBlank() && volumeSerial.isBlank()) {
            // 极少数被裁剪过的系统：退回用户名 + 计算机名，保证仍能生成一个稳定码
            raw.append(";name=").append(nullSafe(System.getenv("COMPUTERNAME")));
            raw.append(";user=").append(nullSafe(System.getProperty("user.name")));
            raw.append(";os=").append(nullSafe(System.getProperty("os.name")));
            raw.append(";arch=").append(nullSafe(System.getProperty("os.arch")));
        }
        return LicenseCode.md5Hex(raw.toString().getBytes(StandardCharsets.UTF_8))
                .toUpperCase(Locale.ROOT);
    }

    /** 读注册表字符串值；失败返回空串。 */
    private static String queryRegistry(String key, String valueName) {
        String output = run("reg", "query", key, "/v", valueName);
        if (output == null) {
            return "";
        }
        for (String line : output.split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.startsWith(valueName)) {
                int split = trimmed.lastIndexOf(valueName);
                String value = trimmed.substring(split + valueName.length()).trim();
                if (!value.isEmpty()) {
                    return value;
                }
            }
        }
        return "";
    }

    /** 系统盘卷序列号；失败返回空串。 */
    private static String queryVolumeSerial() {
        String drive = nullSafe(System.getenv("SystemDrive"));
        if (drive.isBlank()) {
            drive = "C:";
        }
        String output = run("cmd", "/c", "vol", drive);
        if (output == null) {
            return "";
        }
        Matcher matcher = VOLUME_SERIAL.matcher(output);
        if (matcher.find()) {
            return (matcher.group(1) + "-" + matcher.group(2)).toUpperCase(Locale.ROOT);
        }
        return "";
    }

    /**
     * 跑一条短命令并取标准输出；超时、命令不存在、非零退出都返回 {@code null}。
     *
     * <p>Windows 控制台默认用 OEM 代码页，这里统一按 UTF-8 读会乱码，
     * 但 MachineGuid 和卷序列号都是 ASCII，乱码只影响我们忽略的中文提示，不影响解析。
     */
    private static String run(String... command) {
        Process process = null;
        try {
            process = new ProcessBuilder(command)
                    .redirectErrorStream(true)
                    .start();
            if (!process.waitFor(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
                return null;
            }
            try (InputStream in = process.getInputStream()) {
                byte[] bytes = in.readAllBytes();
                String output = new String(bytes, StandardCharsets.ISO_8859_1);
                return process.exitValue() == 0 ? output : null;
            }
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            return null;
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }

    private static String nullSafe(String value) {
        return value == null ? "" : value;
    }
}
