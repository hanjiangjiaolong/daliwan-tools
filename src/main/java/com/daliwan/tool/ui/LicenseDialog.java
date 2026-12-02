package com.daliwan.tool.ui;

import com.daliwan.tool.core.ToolSettings;
import com.daliwan.tool.core.cli.LicenseCommand;
import com.daliwan.tool.core.license.LicenseManager;
import com.daliwan.tool.core.license.LicenseStatus;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

/**
 * 授权窗口：展示机器码、试用剩余天数，输入注册码激活。
 *
 * <p>有两种用法：
 * <ul>
 *   <li>启动时试用已结束：{@code required = true}，不激活就退出程序；</li>
 *   <li>「关于」里主动打开：{@code required = false}，随时可关，激活成功后状态即时刷新。</li>
 * </ul>
 *
 * <p>窗口没有独立样式表：有主窗口时沿用它的主题，启动早期还没有主窗口时
 * 按保存的偏好装一次主题，保证深浅色下都不突兀。
 */
public final class LicenseDialog {

    private final Stage stage = new Stage();
    private final LicenseManager manager;
    private final boolean required;

    private final Label statusLabel = new Label();
    private final Label detailLabel = new Label();
    private final Label messageLabel = new Label();
    private final TextField codeField = new TextField();
    private final Button activateButton = new Button("激活");
    private final Button removeButton = new Button("移除授权");

    private LicenseDialog(Window owner, boolean required) {
        this.manager = LicenseManager.system();
        this.required = required;

        VBox root = new VBox(12,
                buildHeader(),
                buildStatusCard(),
                buildMachineCard(),
                buildActivationCard(),
                buildFooter());
        root.getStyleClass().add("app-root");
        root.setPadding(new Insets(18, 20, 16, 20));

        Scene scene = new Scene(root, 560, 470);
        if (owner != null && owner.isShowing() && owner.getScene() != null) {
            scene.getStylesheets().addAll(owner.getScene().getStylesheets());
        } else {
            ThemeManager.install(scene, ToolSettings.load().theme());
        }
        scene.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ESCAPE && !required) {
                stage.close();
            }
        });

        stage.setScene(scene);
        stage.setTitle("授权 · 大力丸");
        stage.setResizable(false);
        if (owner != null && owner.isShowing()) {
            stage.initOwner(owner);
            stage.initModality(Modality.APPLICATION_MODAL);
        }

        refresh();
    }

    /**
     * 打开授权窗口并等待关闭。
     *
     * @param owner    父窗口，可为 {@code null}（启动早期）
     * @param required true 表示试用结束后的强制激活
     * @return 关闭时是否已处于可用状态（已激活或试用未结束）
     */
    public static boolean show(Window owner, boolean required) {
        LicenseDialog dialog = new LicenseDialog(owner, required);
        dialog.stage.showAndWait();
        return LicenseManager.system().status().usable();
    }

    // ---------------------------------------------------------------- 布局

    private VBox buildHeader() {
        Label title = new Label("授权");
        title.getStyleClass().add("about-app-name");

        Label subtitle = new Label("一台机器一个注册码，激活后永久使用");
        subtitle.getStyleClass().add("hint");

        VBox text = new VBox(2, title, subtitle);
        return text;
    }

    private VBox buildStatusCard() {
        statusLabel.getStyleClass().add("license-status");
        detailLabel.getStyleClass().add("hint");
        detailLabel.setWrapText(true);

        VBox card = new VBox(6, statusLabel, detailLabel);
        card.getStyleClass().add("card");
        return card;
    }

    private VBox buildMachineCard() {
        Label title = new Label("本机机器码");
        title.getStyleClass().add("card-title");

        TextField machine = new TextField();
        machine.setEditable(false);
        machine.setFocusTraversable(false);
        machine.getStyleClass().add("license-code");
        machine.setText(manager.status().formattedMachineCode());
        HBox.setHgrow(machine, Priority.ALWAYS);

        Button copy = UiKit.copyButton("复制", () -> manager.status().formattedMachineCode());

        HBox row = new HBox(8, machine, copy);
        row.setAlignment(Pos.CENTER_LEFT);

        Label hint = new Label("把机器码发给作者换取注册码；换电脑或换系统盘后机器码会变，需要重新获取。");
        hint.getStyleClass().add("hint");
        hint.setWrapText(true);

        VBox card = new VBox(7, title, row, hint);
        card.getStyleClass().add("card");
        return card;
    }

    private VBox buildActivationCard() {
        Label title = new Label("输入注册码");
        title.getStyleClass().add("card-title");

        codeField.setPromptText("32 位十六进制注册码");
        codeField.getStyleClass().add("license-code");
        codeField.setOnAction(event -> activate());
        HBox.setHgrow(codeField, Priority.ALWAYS);

        activateButton.getStyleClass().add("primary-button");
        activateButton.setOnAction(event -> activate());

        HBox row = new HBox(8, codeField, activateButton);
        row.setAlignment(Pos.CENTER_LEFT);

        messageLabel.setWrapText(true);
        messageLabel.getStyleClass().add("hint");

        VBox card = new VBox(7, title, row, messageLabel);
        card.getStyleClass().add("card");
        return card;
    }

    private HBox buildFooter() {
        Label note = new Label("免费试用 " + LicenseManager.TRIAL_DAYS + " 天，试用期内功能不受限制");
        note.getStyleClass().add("hint");
        HBox.setHgrow(note, Priority.ALWAYS);

        Button close = new Button(required ? "退出" : "关闭");
        close.getStyleClass().add(required ? "ghost-button" : "primary-button");
        close.setCancelButton(true);
        close.setOnAction(event -> stage.close());

        removeButton.getStyleClass().add("ghost-button");
        removeButton.setOnAction(event -> removeActivation());
        removeButton.setVisible(false);
        removeButton.setManaged(false);

        HBox footer = new HBox(10, note, removeButton, close);
        footer.setAlignment(Pos.CENTER_LEFT);
        return footer;
    }

    // ---------------------------------------------------------------- 行为

    /** 按当前状态刷新文案与按钮可用性。 */
    private void refresh() {
        LicenseStatus status = manager.status();
        statusLabel.setText(status.summary());
        if (status.activated()) {
            statusLabel.getStyleClass().setAll("license-status", "ok");
            detailLabel.setText("本机已完成激活，配置和功能不会受试用期影响。");
        } else if (status.trialDaysLeft() > 0) {
            statusLabel.getStyleClass().setAll("license-status", "warn");
            detailLabel.setText("试用期到 " + status.trialEndDate()
                    + " 结束；提前输入注册码可立即转为正式授权。");
        } else {
            statusLabel.getStyleClass().setAll("license-status", "bad");
            detailLabel.setText(status.tampered()
                    ? "试用记录校验失败，已按试用结束处理；输入正确注册码即可继续使用。"
                    : "试用已结束。把机器码发给作者获取注册码后，在上方输入即可继续使用。");
        }

        boolean locked = status.activated();
        codeField.setDisable(locked);
        activateButton.setDisable(locked);
        removeButton.setVisible(locked);
        removeButton.setManaged(locked);
        if (locked) {
            codeField.clear();
            messageLabel.setText("");
        }

        if (status.codeMismatch()) {
            setMessage("本机存过注册码，但与当前机器码不匹配（可能换过硬件），请重新激活。", true);
        }
    }

    private void activate() {
        if (manager.status().activated()) {
            return;
        }
        String code = codeField.getText();
        if (code == null || code.isBlank()) {
            setMessage("请输入注册码。", true);
            return;
        }
        LicenseManager.ActivationResult result = manager.activate(code);
        if (result == LicenseManager.ActivationResult.ACTIVATED
                || result == LicenseManager.ActivationResult.ALREADY_ACTIVATED) {
            refresh();
            setMessage(LicenseCommand.messageOf(result), false);
            if (required) {
                stage.close();
            } else {
                codeField.clear();
            }
            return;
        }
        setMessage(LicenseCommand.messageOf(result), true);
    }

    private void removeActivation() {
        if (!manager.status().activated()) {
            refresh();
            return;
        }

        ButtonType remove = new ButtonType("移除", ButtonBar.ButtonData.OK_DONE);
        ButtonType cancel = new ButtonType("取消", ButtonBar.ButtonData.CANCEL_CLOSE);
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
        confirm.initOwner(stage);
        confirm.setTitle("移除授权");
        confirm.setHeaderText("移除本机授权？");
        confirm.setContentText("移除后本机回到未激活状态，试用期不会重置；"
                + "旧注册码仍然有效，需要时可以重新输入。");
        confirm.getButtonTypes().setAll(remove, cancel);
        boolean confirmed = confirm.showAndWait().filter(button -> button == remove).isPresent();
        if (!confirmed) {
            return;
        }

        LicenseManager.RemovalResult result = manager.removeActivation();
        refresh();
        if (result == LicenseManager.RemovalResult.REMOVED) {
            codeField.clear();
            setMessage(LicenseCommand.messageOfRemoval(result), false);
        } else {
            setMessage(LicenseCommand.messageOfRemoval(result), true);
        }
    }

    private void setMessage(String text, boolean error) {
        messageLabel.setText(text);
        messageLabel.getStyleClass().setAll("hint", error ? "status-error" : "license-ok");
    }
}
