package com.daliwan.tool.core.license;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Properties;

/**
 * 授权与试用状态。
 *
 * <p>规则很简单：每台机器一个机器码，注册码 = 机器码的两遍 MD5（{@link LicenseCode}）。
 * 没激活时给 30 天试用，从第一次运行当天算起。状态写在
 * {@code ~/.daliwan/license.properties}，和界面配置分开放，升级、换主题都不会碰它。
 *
 * <p>几条防糊弄的小措施：
 * <ul>
 *   <li>试用起止日期带校验和，手工改日期会让校验失败，按「已结束」处理；</li>
 *   <li>把系统时间往回调不会多出天数：已记录的最后使用日只增不减；</li>
 *   <li>注册码每次启动都拿当前机器码重新校验，换机器后旧码自动失效。</li>
 * </ul>
 *
 * <p>它防的是「把装好的目录拷到另一台电脑直接用」，不是专业破解。真要更强，
 * 得换成非对称签名或联网校验，那已经超出这个小工具的范围。
 */
public final class LicenseManager {

    /** 免费试用天数。 */
    public static final int TRIAL_DAYS = 30;

    /** 默认状态文件。 */
    public static final Path DEFAULT_FILE = Path.of(
            System.getProperty("user.home"), ".daliwan", "license.properties");

    private static final String START_KEY = "trial.start";
    private static final String LAST_SEEN_KEY = "trial.lastSeen";
    private static final String CHECK_KEY = "trial.check";
    private static final String CODE_KEY = "license.code";
    private static final String ACTIVATED_AT_KEY = "license.activatedAt";

    /** 校验和盐值：只防手工改文件，不承担加密职责。 */
    private static final String CHECK_SALT = "daliwan-license-v1";

    private static volatile LicenseManager system;

    private final Path file;
    private final Clock clock;
    private final String machineCode;

    /**
     * 测试与离线工具用：指定状态文件、时钟和机器码。
     *
     * @param file        状态文件
     * @param clock       取「今天」用的时钟
     * @param machineCode 32 位机器码
     */
    public LicenseManager(Path file, Clock clock, String machineCode) {
        this.file = file;
        this.clock = clock;
        this.machineCode = LicenseCode.normalizeMachineCode(machineCode);
    }

    /** 当前机器的单例。 */
    public static LicenseManager system() {
        LicenseManager value = system;
        if (value == null) {
            synchronized (LicenseManager.class) {
                value = system;
                if (value == null) {
                    value = new LicenseManager(DEFAULT_FILE, Clock.systemDefaultZone(),
                            MachineFingerprint.machineCode());
                    system = value;
                }
            }
        }
        return value;
    }

    /** 当前授权状态；第一次调用会写下试用起始日。 */
    public LicenseStatus status() {
        long today = LocalDate.now(clock).toEpochDay();
        Properties properties = load();
        String startRaw = properties.getProperty(START_KEY);
        String lastSeenRaw = properties.getProperty(LAST_SEEN_KEY);

        boolean tampered = false;
        long start;
        long lastSeen;
        if (startRaw == null) {
            // 第一次运行：试用从今天开始
            start = today;
            lastSeen = today;
        } else {
            start = parseLong(startRaw, Long.MIN_VALUE);
            lastSeen = parseLong(lastSeenRaw, Long.MIN_VALUE);
            if (start == Long.MIN_VALUE || lastSeen == Long.MIN_VALUE
                    || !checkOf(start, lastSeen).equals(properties.getProperty(CHECK_KEY))) {
                // 日期被改过或文件损坏：不再给新的 30 天，直接按试用结束处理
                tampered = true;
                start = today - TRIAL_DAYS;
                lastSeen = today;
            }
        }

        // 时间回拨不增加剩余天数：以记录过的最后使用日为准
        long effectiveToday = Math.max(today, lastSeen);
        if (effectiveToday < start) {
            effectiveToday = start;
        }
        int daysLeft = (int) Math.max(0, Math.min(TRIAL_DAYS, TRIAL_DAYS - (effectiveToday - start)));

        String storedCode = properties.getProperty(CODE_KEY, "");
        boolean activated = LicenseCode.isValidFor(storedCode, machineCode);
        boolean codeMismatch = !activated && !storedCode.isBlank();

        long newLastSeen = Math.max(today, lastSeen);
        if (startRaw == null || tampered || newLastSeen != lastSeen) {
            properties.setProperty(START_KEY, Long.toString(start));
            properties.setProperty(LAST_SEEN_KEY, Long.toString(newLastSeen));
            properties.setProperty(CHECK_KEY, checkOf(start, newLastSeen));
            save(properties);
        }

        return new LicenseStatus(machineCode, activated, daysLeft,
                start + TRIAL_DAYS, tampered, codeMismatch);
    }

    /**
     * 用注册码激活当前机器。
     *
     * <p>成功才写文件；格式不对、码不属于本机都原样保留旧状态。
     */
    public ActivationResult activate(String input) {
        String normalized = LicenseCode.normalizeCode(input);
        if (normalized == null) {
            return ActivationResult.INVALID_FORMAT;
        }
        if (!LicenseCode.isValidFor(normalized, machineCode)) {
            return ActivationResult.WRONG_MACHINE;
        }

        Properties properties = load();
        String existing = properties.getProperty(CODE_KEY, "");
        if (LicenseCode.isValidFor(existing, machineCode)) {
            return ActivationResult.ALREADY_ACTIVATED;
        }

        long today = LocalDate.now(clock).toEpochDay();
        // 试用字段缺失时补一份合法记录，避免下次启动把「激活」误判成篡改
        long start = parseLong(properties.getProperty(START_KEY), today);
        long lastSeen = parseLong(properties.getProperty(LAST_SEEN_KEY), today);
        if (start == Long.MIN_VALUE || lastSeen == Long.MIN_VALUE) {
            start = today;
            lastSeen = today;
        }
        properties.setProperty(START_KEY, Long.toString(start));
        properties.setProperty(LAST_SEEN_KEY, Long.toString(lastSeen));
        properties.setProperty(CHECK_KEY, checkOf(start, lastSeen));
        properties.setProperty(CODE_KEY, LicenseCode.format(normalized));
        properties.setProperty(ACTIVATED_AT_KEY, Long.toString(today));

        return save(properties) ? ActivationResult.ACTIVATED : ActivationResult.WRITE_FAILED;
    }

    /** 状态文件位置，排障时显示用。 */
    public Path file() {
        return file;
    }

    /**
     * 移除本机授权：只清掉注册码，保留试用起止记录。
     *
     * <p>不会重置 30 天试用，也不会让旧注册码失效——注册码是按机器码算出来的，
     * 用户随时可以再输一次。这里做的是「解绑本机」，不是「吊销授权」。
     */
    public RemovalResult removeActivation() {
        Properties properties = load();
        String existing = properties.getProperty(CODE_KEY, "");
        if (existing.isBlank()) {
            return RemovalResult.NOT_ACTIVATED;
        }
        properties.remove(CODE_KEY);
        properties.remove(ACTIVATED_AT_KEY);
        return save(properties) ? RemovalResult.REMOVED : RemovalResult.WRITE_FAILED;
    }

    private Properties load() {
        Properties properties = new Properties();
        if (!Files.isRegularFile(file)) {
            return properties;
        }
        try (InputStream in = Files.newInputStream(file)) {
            properties.load(in);
        } catch (IOException ignored) {
            // 读不出来就当作没有记录：宁可少给几天，也不能让程序起不来
        }
        return properties;
    }

    /** 原子写：先写临时文件再替换，断电时不会留下半截配置。 */
    private boolean save(Properties properties) {
        try {
            Path parent = file.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Path temp = Files.createTempFile(parent, "license-", ".tmp");
            try (OutputStream out = Files.newOutputStream(temp)) {
                properties.store(out, "Daliwan license");
            }
            try {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static long parseLong(String value, long fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /** 试用日期的简单校验和，防止手工改数字延长试用。 */
    private static String checkOf(long start, long lastSeen) {
        String material = CHECK_SALT + "|" + start + "|" + lastSeen;
        return LicenseCode.md5Hex(material.getBytes(StandardCharsets.UTF_8));
    }

    /** 激活结果。 */
    public enum ActivationResult {
        /** 激活成功。 */
        ACTIVATED,
        /** 本机已经激活过。 */
        ALREADY_ACTIVATED,
        /** 注册码格式不对（不是 32 位十六进制）。 */
        INVALID_FORMAT,
        /** 注册码不属于这台机器。 */
        WRONG_MACHINE,
        /** 状态文件写不进去。 */
        WRITE_FAILED
    }

    /** 移除授权的结果。 */
    public enum RemovalResult {
        /** 已清除本机授权。 */
        REMOVED,
        /** 本机本来就没有授权。 */
        NOT_ACTIVATED,
        /** 状态文件写不进去。 */
        WRITE_FAILED
    }
}
