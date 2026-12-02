package com.daliwan.tool;

import com.daliwan.tool.core.cli.AvifCommand;
import com.daliwan.tool.core.cli.CsvCommand;
import com.daliwan.tool.core.cli.ImageCompressCommand;
import com.daliwan.tool.core.cli.ImagePdfCommand;
import com.daliwan.tool.core.cli.LicenseCommand;
import com.daliwan.tool.core.cli.OfficeCommand;
import com.daliwan.tool.core.cli.PdfCommand;
import com.daliwan.tool.core.cli.PdfCompressCommand;
import com.daliwan.tool.core.cli.PdfImageCommand;
import com.daliwan.tool.core.cli.PdfLongImageCommand;
import com.daliwan.tool.core.cli.SvgCommand;
import com.daliwan.tool.core.cli.UpdateCommand;
import com.daliwan.tool.ui.LicenseGate;

/**
 * 独立启动类。
 *
 * <p>非模块化（classpath）方式运行时，若主类直接继承 {@code Application}，
 * JVM 启动会报 “JavaFX runtime components are missing”。用一个普通类转一道，
 * 即可通过 {@code java -cp ... Launcher} 正常启动。
 *
 * <p>这里也是「跑完就退出」的命令行入口：带转换开关（{@code --to-pdf}、{@code --to-docx}、
 * {@code --to-image}、{@code --image-to-pdf}、{@code --avif-to-jpg}、{@code --svg-to-ico} …）
 * 时只做一次转换，带 {@code --update-block on / off / status} 时只动一次更新开关，
 * 两者都不拉起 JavaFX。
 */
public final class Launcher {

    private Launcher() {
    }

    public static void main(String[] args) {
        // 授权命令本身不受试用期限制：试用结束后用户仍要能查机器码、完成激活
        if (LicenseCommand.matches(args)) {
            int exit = LicenseCommand.run(args);
            if (exit != 0) {
                System.exit(exit);
            }
            return;
        }
        if (needsLicense(args) && !LicenseGate.ensureActivated()) {
            // 转换类命令行被授权拦下时要给脚本一个失败码，不能假装成功
            System.exit(2);
            return;
        }
        if (PdfCommand.matches(args)) {
            PdfCommand.run(args);
            return;
        }
        if (OfficeCommand.matches(args)) {
            OfficeCommand.run(args);
            return;
        }
        if (PdfImageCommand.matches(args)) {
            PdfImageCommand.run(args);
            return;
        }
        if (PdfLongImageCommand.matches(args)) {
            PdfLongImageCommand.run(args);
            return;
        }
        if (PdfCompressCommand.matches(args)) {
            PdfCompressCommand.run(args);
            return;
        }
        if (ImagePdfCommand.matches(args)) {
            ImagePdfCommand.run(args);
            return;
        }
        if (ImageCompressCommand.matches(args)) {
            ImageCompressCommand.run(args);
            return;
        }
        if (AvifCommand.matches(args)) {
            AvifCommand.run(args);
            return;
        }
        if (CsvCommand.matches(args)) {
            CsvCommand.run(args);
            return;
        }
        if (SvgCommand.matches(args)) {
            SvgCommand.run(args);
            return;
        }
        if (UpdateCommand.matches(args)) {
            UpdateCommand.run(args);
            return;
        }
        // 走到这里就是开主界面：试用结束后先让用户激活，再起 JavaFX
        if (!LicenseGate.ensureActivated()) {
            return;
        }
        DaliwanApplication.main(args);
    }

    /** 这些开关都会真正产出文件，必须先过授权；更新开关不在此列。 */
    private static boolean needsLicense(String[] args) {
        return PdfCommand.matches(args)
                || OfficeCommand.matches(args)
                || PdfImageCommand.matches(args)
                || PdfLongImageCommand.matches(args)
                || PdfCompressCommand.matches(args)
                || ImagePdfCommand.matches(args)
                || ImageCompressCommand.matches(args)
                || AvifCommand.matches(args)
                || CsvCommand.matches(args)
                || SvgCommand.matches(args);
    }
}
