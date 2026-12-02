package com.daliwan.tool.core.cli;

import com.daliwan.tool.core.license.LicenseManager;
import com.daliwan.tool.core.license.LicenseStatus;

/**
 * 授权相关的命令行开关。
 *
 * <pre>
 * 大力丸.exe --license-status                     查看机器码与试用/激活状态
 * 大力丸.exe --license-activate "F52F9E2B1670724A7E7E00FF6B9D7006"   用注册码激活本机
 * 大力丸.exe --license-remove                     移除本机授权（回到未激活状态）
 * </pre>
 *
 * <p>这两条命令不拉起界面，也不受试用期限制：试用结束后，用户仍然可以拿到机器码、
 * 完成激活。右键转换本身是受限制的（见 {@code Launcher}）。
 */
public final class LicenseCommand {

    /** 查看状态。 */
    public static final String STATUS_FLAG = "--license-status";

    /** 激活本机。 */
    public static final String ACTIVATE_FLAG = "--license-activate";

    /** 移除本机授权。 */
    public static final String REMOVE_FLAG = "--license-remove";

    private LicenseCommand() {
    }

    /** 命令行里是否带了授权开关。 */
    public static boolean matches(String[] args) {
        if (args == null) {
            return false;
        }
        for (String argument : args) {
            if (STATUS_FLAG.equals(argument) || ACTIVATE_FLAG.equals(argument)
                    || REMOVE_FLAG.equals(argument)) {
                return true;
            }
        }
        return false;
    }

    /** 执行一次授权命令；返回进程退出码，0 表示成功。 */
    public static int run(String[] args) {
        LicenseManager manager = LicenseManager.system();
        if (contains(args, STATUS_FLAG)) {
            LicenseStatus status = manager.status();
            System.out.println("机器码：" + status.formattedMachineCode());
            System.out.println("状态：" + status.summary());
            System.out.println("授权文件：" + manager.file());
            if (status.codeMismatch()) {
                System.out.println("提示：本机存过注册码，但与当前机器码不匹配（可能换过硬件或改过机器码）。");
            }
            if (status.tampered()) {
                System.out.println("提示：试用记录校验失败，已按试用结束处理。");
            }
            return 0;
        }
        if (contains(args, REMOVE_FLAG)) {
            LicenseManager.RemovalResult result = manager.removeActivation();
            System.out.println(messageOfRemoval(result));
            return switch (result) {
                case REMOVED, NOT_ACTIVATED -> 0;
                case WRITE_FAILED -> 1;
            };
        }
        String code = valueOf(args, ACTIVATE_FLAG);
        if (code == null) {
            System.out.println("用法：大力丸.exe " + ACTIVATE_FLAG
                    + " \"F52F9E2B1670724A7E7E00FF6B9D7006\"");
            return 2;
        }
        LicenseManager.ActivationResult result = manager.activate(code);
        System.out.println(messageOf(result));
        return result == LicenseManager.ActivationResult.ACTIVATED
                || result == LicenseManager.ActivationResult.ALREADY_ACTIVATED ? 0 : 1;
    }

    private static boolean contains(String[] args, String flag) {
        if (args == null) {
            return false;
        }
        for (String argument : args) {
            if (flag.equals(argument)) {
                return true;
            }
        }
        return false;
    }

    /** 取开关后面那个参数。 */
    private static String valueOf(String[] args, String flag) {
        if (args == null) {
            return null;
        }
        for (int i = 0; i < args.length; i++) {
            if (flag.equals(args[i]) && i + 1 < args.length) {
                String value = args[i + 1].trim();
                return value.isEmpty() ? null : value;
            }
        }
        return null;
    }

    /** 激活结果对应的中文提示，界面和命令行共用。 */
    public static String messageOf(LicenseManager.ActivationResult result) {
        return switch (result) {
            case ACTIVATED -> "激活成功，感谢支持。";
            case ALREADY_ACTIVATED -> "本机已经激活过了。";
            case INVALID_FORMAT -> "注册码格式不对：应为 32 位十六进制。";
            case WRONG_MACHINE -> "注册码不属于这台机器，请核对机器码后重新获取。";
            case WRITE_FAILED -> "激活信息写入失败，请检查用户目录是否可写。";
        };
    }

    /** 移除授权结果对应的中文提示。 */
    public static String messageOfRemoval(LicenseManager.RemovalResult result) {
        return switch (result) {
            case REMOVED -> "已移除本机授权，程序回到未激活状态。";
            case NOT_ACTIVATED -> "本机当前没有可移除的授权。";
            case WRITE_FAILED -> "授权信息写入失败，请检查用户目录是否可写。";
        };
    }
}
