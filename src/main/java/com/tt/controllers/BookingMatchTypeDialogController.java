package com.tt.controllers;

import com.tt.ui.SoundPlayer;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.stage.Stage;

public class BookingMatchTypeDialogController {

    @FXML private Label slotInfoLabel;
    @FXML private Label helperLabel;
    @FXML private ToggleButton singlesToggle;
    @FXML private ToggleButton doublesToggle;

    private final ToggleGroup toggleGroup = new ToggleGroup();
    private String selectedMatchType;

    @FXML
    private void initialize() {
        singlesToggle.setToggleGroup(toggleGroup);
        doublesToggle.setToggleGroup(toggleGroup);
        singlesToggle.setSelected(true);
        helperLabel.setText("Choose match type and confirm your booking.");
    }

    public void setSlotDetails(int tableNumber, String timeText) {
        slotInfoLabel.setText("Table " + tableNumber + "  •  " + timeText);
    }

    public String getSelectedMatchType() {
        return selectedMatchType;
    }

    @FXML
    private void handleConfirm() {
        SoundPlayer.playClickSound();

        if (toggleGroup.getSelectedToggle() == null) {
            helperLabel.setText("Please choose Singles or Doubles.");
            return;
        }

        selectedMatchType = toggleGroup.getSelectedToggle() == singlesToggle ? "Singles" : "Doubles";
        closeWindow();
    }

    @FXML
    private void handleCancel() {
        SoundPlayer.playClickSound();

        selectedMatchType = null;
        closeWindow();
    }

    @FXML
    private void handleClose() {
        handleCancel();
    }

    private void closeWindow() {
        Stage stage = (Stage) slotInfoLabel.getScene().getWindow();
        stage.close();
    }
}
