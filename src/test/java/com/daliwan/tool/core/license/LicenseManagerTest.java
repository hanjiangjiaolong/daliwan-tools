package com.daliwan.tool.core.license;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LicenseManagerTest {

    private static final String MACHINE = "0123456789ABCDEF0123456789ABCDEF";

    private static Clock at(String date) {
        return Clock.fixed(Instant.parse(date + "T12:00:00Z"), ZoneOffset.UTC);
    }

    @Test
    @DisplayName("第一次运行从当天起给满 30 天")
    void startsTrialOnFirstRun(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("license.properties");
        LicenseStatus status = new LicenseManager(file, at("2026-01-01"), MACHINE).status();

        assertEquals(30, status.trialDaysLeft());
        assertEquals(LocalDate.of(2026, 1, 31), status.trialEndDate());
        assertTrue(status.usable());
        assertFalse(status.activated());
        assertTrue(Files.isRegularFile(file), "首次运行应写下试用起始日");
    }

    @Test
    @DisplayName("第 30 天结束：最后一天仍有 1 天，次日归零")
    void expiresAfterThirtyDays(@TempDir Path dir) {
        Path file = dir.resolve("license.properties");
        new LicenseManager(file, at("2026-01-01"), MACHINE).status();

        LicenseStatus lastDay = new LicenseManager(file, at("2026-01-30"), MACHINE).status();
        assertEquals(1, lastDay.trialDaysLeft());
        assertTrue(lastDay.usable());

        LicenseStatus expired = new LicenseManager(file, at("2026-01-31"), MACHINE).status();
        assertEquals(0, expired.trialDaysLeft());
        assertFalse(expired.usable());
    }

    @Test
    @DisplayName("把系统时间往回调不会多出试用天数")
    void clockRollbackDoesNotExtendTrial(@TempDir Path dir) {
        Path file = dir.resolve("license.properties");
        new LicenseManager(file, at("2026-01-01"), MACHINE).status();
        assertEquals(20, new LicenseManager(file, at("2026-01-11"), MACHINE).status().trialDaysLeft());

        // 回拨到第 6 天：仍按记录过的第 11 天算，不该变回 25 天
        LicenseStatus rolledBack = new LicenseManager(file, at("2026-01-06"), MACHINE).status();
        assertEquals(20, rolledBack.trialDaysLeft());

        assertEquals(19, new LicenseManager(file, at("2026-01-12"), MACHINE).status().trialDaysLeft());
    }

    @Test
    @DisplayName("本机注册码激活后永久可用，换实例仍生效")
    void activatesWithOwnCode(@TempDir Path dir) {
        Path file = dir.resolve("license.properties");
        LicenseManager manager = new LicenseManager(file, at("2026-01-01"), MACHINE);
        String code = LicenseCode.forMachine(MACHINE);

        assertEquals(LicenseManager.ActivationResult.ACTIVATED, manager.activate(code));
        assertTrue(manager.status().activated());

        // 一年后、重新打开程序都仍是已激活
        LicenseStatus muchLater = new LicenseManager(file, at("2027-06-01"), MACHINE).status();
        assertTrue(muchLater.activated());
        assertTrue(muchLater.usable());
    }

    @Test
    @DisplayName("带连字符、小写的注册码也能激活")
    void acceptsFormattedCode(@TempDir Path dir) {
        Path file = dir.resolve("license.properties");
        LicenseManager manager = new LicenseManager(file, at("2026-01-01"), MACHINE);
        String formatted = LicenseCode.format(LicenseCode.forMachine(MACHINE)).toLowerCase();

        assertEquals(LicenseManager.ActivationResult.ACTIVATED, manager.activate(formatted));
        assertTrue(manager.status().activated());
    }

    @Test
    @DisplayName("别的机器的码、格式错的码都拒绝，且不改动状态")
    void rejectsWrongCode(@TempDir Path dir) {
        Path file = dir.resolve("license.properties");
        LicenseManager manager = new LicenseManager(file, at("2026-01-01"), MACHINE);
        String otherCode = LicenseCode.forMachine("FEDCBA9876543210FEDCBA9876543210");

        assertEquals(LicenseManager.ActivationResult.WRONG_MACHINE, manager.activate(otherCode));
        assertEquals(LicenseManager.ActivationResult.INVALID_FORMAT, manager.activate("1234"));
        assertFalse(manager.status().activated());
        assertTrue(manager.status().usable(), "试用仍然有效");
    }

    @Test
    @DisplayName("重复激活同一台机器返回「已激活」")
    void reportsAlreadyActivated(@TempDir Path dir) {
        Path file = dir.resolve("license.properties");
        LicenseManager manager = new LicenseManager(file, at("2026-01-01"), MACHINE);
        String code = LicenseCode.forMachine(MACHINE);

        assertEquals(LicenseManager.ActivationResult.ACTIVATED, manager.activate(code));
        assertEquals(LicenseManager.ActivationResult.ALREADY_ACTIVATED, manager.activate(code));
    }

    @Test
    @DisplayName("换机器后旧注册码失效，按未激活处理")
    void codeStopsMatchingOnAnotherMachine(@TempDir Path dir) {
        Path file = dir.resolve("license.properties");
        LicenseManager original = new LicenseManager(file, at("2026-01-01"), MACHINE);
        original.activate(LicenseCode.forMachine(MACHINE));

        LicenseStatus moved = new LicenseManager(
                file, at("2026-01-02"), "FEDCBA9876543210FEDCBA9876543210").status();
        assertFalse(moved.activated());
        assertTrue(moved.codeMismatch());
        assertTrue(moved.usable(), "还在试用期内，仍可用");
    }

    @Test
    @DisplayName("手工改试用日期会被校验和识破，按试用结束处理")
    void tamperedTrialIsExpired(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("license.properties");
        new LicenseManager(file, at("2026-01-01"), MACHINE).status();

        Properties properties = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            properties.load(in);
        }
        // 把起始日改成很久以前、最后使用日也改小，但不改校验和
        properties.setProperty("trial.start", "19000");
        properties.setProperty("trial.lastSeen", "19000");
        try (OutputStream out = Files.newOutputStream(file)) {
            properties.store(out, null);
        }

        LicenseStatus tampered = new LicenseManager(file, at("2026-01-01"), MACHINE).status();
        assertTrue(tampered.tampered());
        assertEquals(0, tampered.trialDaysLeft());
        assertFalse(tampered.usable());
    }

    @Test
    @DisplayName("移除授权后回到未激活，试用进度不重置")
    void removesActivationWithoutRestartingTrial(@TempDir Path dir) {
        Path file = dir.resolve("license.properties");
        LicenseManager manager = new LicenseManager(file, at("2026-01-01"), MACHINE);
        String code = LicenseCode.forMachine(MACHINE);
        manager.activate(code);

        LicenseStatus onDayTen = new LicenseManager(file, at("2026-01-10"), MACHINE).status();
        assertEquals(21, onDayTen.trialDaysLeft());

        LicenseManager dayTen = new LicenseManager(file, at("2026-01-10"), MACHINE);
        assertEquals(LicenseManager.RemovalResult.REMOVED, dayTen.removeActivation());

        LicenseStatus removed = dayTen.status();
        assertFalse(removed.activated());
        assertEquals(21, removed.trialDaysLeft(), "移除授权不应重新送 30 天");
        assertFalse(removed.codeMismatch());

        // 旧码仍然有效，可以再次激活
        assertEquals(LicenseManager.ActivationResult.ACTIVATED, dayTen.activate(code));
        assertTrue(dayTen.status().activated());
    }

    @Test
    @DisplayName("本来没授权时移除返回「没有可移除的授权」")
    void removeWithoutActivation(@TempDir Path dir) {
        Path file = dir.resolve("license.properties");
        LicenseManager manager = new LicenseManager(file, at("2026-01-01"), MACHINE);

        assertEquals(LicenseManager.RemovalResult.NOT_ACTIVATED, manager.removeActivation());
        assertFalse(Files.exists(file), "没有授权时不应凭空写出状态文件");
    }

    @Test
    @DisplayName("文件不存在、内容为空都从当天重新开始，不抛异常")
    void toleratesMissingOrEmptyFile(@TempDir Path dir) throws Exception {
        Path empty = dir.resolve("empty.properties");
        Files.writeString(empty, "");

        LicenseStatus status = new LicenseManager(empty, at("2026-01-01"), MACHINE).status();
        assertEquals(30, status.trialDaysLeft());
        assertTrue(status.usable());
    }
}
