package com.tt.ui;

import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import com.tt.ui.SoundPlayer;

public class AppMessageDialogController {

    @FXML private VBox rootContainer;
    @FXML private Label titleLabel;
    @FXML private Label headerLabel;
    @FXML private Label contentLabel;

    private Stage stage;

    public void setStage(Stage stage) {
        this.stage = stage;
    }

    public void configure(Alert.AlertType type, String title, String header, String content) {
        titleLabel.setText(title == null ? "Notice" : title);
        headerLabel.setText(header == null ? "" : header);
        contentLabel.setText(content == null ? "" : content);

        rootContainer.getStyleClass().removeAll("app-modal-info", "app-modal-warning", "app-modal-error");
        if (type == Alert.AlertType.ERROR) {
            rootContainer.getStyleClass().add("app-modal-error");
        } else if (type == Alert.AlertType.WARNING) {
            rootContainer.getStyleClass().add("app-modal-warning");
        } else {
            rootContainer.getStyleClass().add("app-modal-info");
        }
    }

    @FXML
    private void handleOk() {
        SoundPlayer.playClickSound();

        close();
    }

    @FXML
    private void handleClose() {
        SoundPlayer.playClickSound();

        close();
    }

    private void close() {
        if (stage != null) {
            stage.close();
            return;
        }
        Stage current = (Stage) rootContainer.getScene().getWindow();
        current.close();
    }
}
