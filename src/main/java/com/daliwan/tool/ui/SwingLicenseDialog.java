package com.daliwan.tool.ui;

import com.daliwan.tool.core.cli.LicenseCommand;
import com.daliwan.tool.core.license.LicenseManager;
import com.daliwan.tool.core.license.LicenseStatus;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 右键命令用的授权窗口。
 *
 * <p>命令行流程不启动 JavaFX，试用结束时不能复用 {@link LicenseDialog}；
 * 这里用 Swing 做一个同信息量的小窗：机器码、剩余天数、注册码输入，激活成功才返回。
 * 只在试用结束后出现，平时右键转换不会弹任何窗。
 *
 * <p>关闭窗口或点「退出」都返回 false，调用方据此中止本次转换。
 */
public final class SwingLicenseDialog {

    private SwingLicenseDialog() {
    }

    /** 试用已结束或未激活时弹窗；返回是否已激活。 */
    public static boolean ensureActivated() {
        LicenseManager manager = LicenseManager.system();
        if (manager.status().usable()) {
            return true;
        }
        if (GraphicsEnvironment.isHeadless()) {
            System.err.println("试用已结束，请运行 大力丸.exe 输入注册码激活。");
            System.err.println("机器码：" + manager.status().formattedMachineCode());
            return false;
        }

        AtomicBoolean activated = new AtomicBoolean(false);
        Runnable task = () -> activated.set(open(manager));
        try {
            if (SwingUtilities.isEventDispatchThread()) {
                task.run();
            } else {
                SwingUtilities.invokeAndWait(task);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception e) {
            // 界面起不来时至少把机器码留在控制台，用户还能找作者要码
            System.err.println("授权窗口打开失败：" + e.getMessage());
            System.err.println("机器码：" + manager.status().formattedMachineCode());
            return false;
        }
        return activated.get();
    }

    private static boolean open(LicenseManager manager) {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
            // 系统外观不可用就用默认的，不影响功能
        }

        LicenseStatus status = manager.status();
        JDialog dialog = new JDialog((java.awt.Frame) null, "授权 · 大力丸", true);
        dialog.setDefaultCloseOperation(JDialog.DO_NOTHING_ON_CLOSE);

        JPanel content = new JPanel();
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        content.setBorder(BorderFactory.createEmptyBorder(18, 20, 16, 20));

        JLabel title = new JLabel("授权");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 18f));
        title.setAlignmentX(0f);
        content.add(title);
        content.add(Box.createVerticalStrut(4));

        JLabel summary = new JLabel(status.summary());
        summary.setFont(summary.getFont().deriveFont(Font.BOLD, 13f));
        summary.setForeground(status.activated() ? new Color(0x15, 0x80, 0x3D)
                : new Color(0xB4, 0x53, 0x09));
        summary.setAlignmentX(0f);
        content.add(summary);
        content.add(Box.createVerticalStrut(4));

        JLabel detail = new JLabel("<html><body style='width:430px'>"
                + "试用已结束。把下面的机器码发给作者获取注册码，输入后即可继续使用；"
                + "一台机器一个码，换机器后需要重新获取。"
                + "</body></html>");
        detail.setAlignmentX(0f);
        content.add(detail);
        content.add(Box.createVerticalStrut(14));

        JLabel machineTitle = new JLabel("本机机器码");
        machineTitle.setFont(machineTitle.getFont().deriveFont(Font.BOLD, 12f));
        machineTitle.setAlignmentX(0f);
        content.add(machineTitle);
        content.add(Box.createVerticalStrut(5));

        JTextField machine = new JTextField(status.formattedMachineCode());
        machine.setEditable(false);
        machine.setFont(new Font("Consolas", Font.PLAIN, 13));
        JButton copy = new JButton("复制");
        copy.addActionListener(event -> Toolkit.getDefaultToolkit().getSystemClipboard()
                .setContents(new StringSelection(status.formattedMachineCode()), null));
        JPanel machineRow = new JPanel(new BorderLayout(8, 0));
        machineRow.add(machine, BorderLayout.CENTER);
        machineRow.add(copy, BorderLayout.EAST);
        machineRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        machineRow.setAlignmentX(0f);
        content.add(machineRow);
        content.add(Box.createVerticalStrut(14));

        JLabel codeTitle = new JLabel("输入注册码");
        codeTitle.setFont(codeTitle.getFont().deriveFont(Font.BOLD, 12f));
        codeTitle.setAlignmentX(0f);
        content.add(codeTitle);
        content.add(Box.createVerticalStrut(5));

        JTextField code = new JTextField();
        code.setFont(new Font("Consolas", Font.PLAIN, 13));
        JButton activate = new JButton("激活");
        JPanel codeRow = new JPanel(new BorderLayout(8, 0));
        codeRow.add(code, BorderLayout.CENTER);
        codeRow.add(activate, BorderLayout.EAST);
        codeRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        codeRow.setAlignmentX(0f);
        content.add(codeRow);
        content.add(Box.createVerticalStrut(8));

        JLabel message = new JLabel(" ");
        message.setAlignmentX(0f);
        content.add(message);
        content.add(Box.createVerticalStrut(10));

        JPanel footer = new JPanel(new BorderLayout());
        JLabel note = new JLabel("免费试用 " + LicenseManager.TRIAL_DAYS + " 天");
        JButton exit = new JButton("退出");
        footer.add(note, BorderLayout.WEST);
        footer.add(exit, BorderLayout.EAST);
        footer.setAlignmentX(0f);
        footer.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));
        content.add(footer);

        Runnable submit = () -> {
            LicenseManager.ActivationResult result = manager.activate(code.getText());
            if (result == LicenseManager.ActivationResult.ACTIVATED
                    || result == LicenseManager.ActivationResult.ALREADY_ACTIVATED) {
                message.setForeground(new Color(0x15, 0x80, 0x3D));
                message.setText(LicenseCommand.messageOf(result));
                dialog.dispose();
                return;
            }
            message.setForeground(new Color(0xC0, 0x39, 0x2B));
            message.setText(LicenseCommand.messageOf(result));
        };
        activate.addActionListener(event -> submit.run());
        code.addActionListener(event -> submit.run());
        exit.addActionListener(event -> dialog.dispose());
        dialog.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                dialog.dispose();
            }
        });

        dialog.getRootPane().setDefaultButton(activate);
        dialog.setContentPane(content);
        dialog.pack();
        dialog.setMinimumSize(new Dimension(500, dialog.getHeight()));
        dialog.setLocationRelativeTo(null);
        dialog.setVisible(true);
        return manager.status().activated();
    }
}
