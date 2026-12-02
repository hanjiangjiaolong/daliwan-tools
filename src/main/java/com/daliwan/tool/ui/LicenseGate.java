package com.daliwan.tool.ui;

/**
 * 授权闸门：主界面启动与右键命令在开工前都先过这一道。
 *
 * <p>试用未结束直接放行，不打扰用户；试用结束才弹授权窗口。
 * 两个入口都用 Swing 版（{@link SwingLicenseDialog}）：
 * 主界面此时还没起 JavaFX，右键命令本来就不起 JavaFX，统一一套最省事，
 * 激活后写的是同一份授权文件，进主界面后「关于 ▸ 授权管理」能看到最新状态。
 */
public final class LicenseGate {

    private LicenseGate() {
    }

    /** 返回 false 表示用户没有激活，调用方应中止启动或本次转换。 */
    public static boolean ensureActivated() {
        return SwingLicenseDialog.ensureActivated();
    }
}
