package com.daliwan.tool.core.license;

import java.time.LocalDate;

/**
 * 一次授权检查的结果。
 *
 * @param machineCode      本机机器码（32 位大写十六进制）
 * @param activated        注册码是否与本机匹配
 * @param trialDaysLeft    试用剩余天数，0 表示试用已结束
 * @param trialEndEpochDay 试用到期日（epoch day）
 * @param tampered         试用记录是否被改动过（校验和对不上）
 * @param codeMismatch     本地存过注册码，但与当前机器不匹配（换机或改过机器码）
 */
public record LicenseStatus(String machineCode,
                            boolean activated,
                            int trialDaysLeft,
                            long trialEndEpochDay,
                            boolean tampered,
                            boolean codeMismatch) {

    /** 能不能继续用：已激活，或试用还没结束。 */
    public boolean usable() {
        return activated || trialDaysLeft > 0;
    }

    /** 4 组 8 位的机器码，给用户抄写或复制。 */
    public String formattedMachineCode() {
        return LicenseCode.format(machineCode);
    }

    /** 试用到期日。 */
    public LocalDate trialEndDate() {
        return LocalDate.ofEpochDay(trialEndEpochDay);
    }

    /** 设置页/授权窗口里的一行状态文案。 */
    public String summary() {
        if (activated) {
            return "已激活 · 永久授权";
        }
        if (trialDaysLeft > 0) {
            return "免费试用剩余 " + trialDaysLeft + " 天（至 " + trialEndDate() + "）";
        }
        return "试用已结束，请输入注册码激活";
    }
}
