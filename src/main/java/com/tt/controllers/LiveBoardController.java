package com.tt.controllers;

import com.tt.Session;
import com.tt.database.DatabaseManager;
import com.tt.models.Player;
import com.tt.ui.UiTheme;
import com.tt.ui.SoundPlayer;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.stage.Stage;

import java.util.List;

public class LiveBoardController {

    @FXML private Label myStatusLabel;
    @FXML private Label myCreditsLabel;
    @FXML private Label infoLabel;
    @FXML private Button toggleAvailabilityButton;

    @FXML private TableView<LiveRow> availabilityTable;
    @FXML private TableColumn<LiveRow, String> nameColumn;
    @FXML private TableColumn<LiveRow, String> cmsColumn;
    @FXML private TableColumn<LiveRow, Integer> eloColumn;
    @FXML private TableColumn<LiveRow, String> updatedColumn;

    public static class LiveRow {
        private final String name;
        private final String cmsId;
        private final int elo;
        private final String updatedAt;

        public LiveRow(String name, String cmsId, int elo, String updatedAt) {
            this.name = name;
            this.cmsId = cmsId;
            this.elo = elo;
            this.updatedAt = updatedAt;
        }

        public String getName() {
            return name;
        }

        public String getCmsId() {
            return cmsId;
        }

        public int getElo() {
            return elo;
        }

        public String getUpdatedAt() {
            return updatedAt;
        }
    }

    public void initialize() {
        if (Session.getPlayer() == null) {
            infoLabel.setText("No logged-in player found.");
            return;
        }

        nameColumn.setCellValueFactory(new PropertyValueFactory<>("name"));
        cmsColumn.setCellValueFactory(new PropertyValueFactory<>("cmsId"));
        eloColumn.setCellValueFactory(new PropertyValueFactory<>("elo"));
        updatedColumn.setCellValueFactory(new PropertyValueFactory<>("updatedAt"));
        availabilityTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);

        refreshCurrentPlayer();
        refreshAvailabilityList();
    }

    @FXML
    private void handleToggleAvailability() {
        SoundPlayer.playClickSound();

        Player player = Session.getPlayer();
        if (player == null) {
            infoLabel.setText("No logged-in player found.");
            return;
        }

        boolean currentlyAvailable = DatabaseManager.isAvailableToPlayNow(player.getCmsId());
        boolean updated = DatabaseManager.setAvailableToPlayNow(player.getCmsId(), !currentlyAvailable);
        if (!updated) {
            infoLabel.setText("Could not update your availability status.");
            return;
        }

        refreshCurrentPlayer();
        refreshAvailabilityList();
        infoLabel.setText(currentlyAvailable ? "You are now OFFLINE." : "You are now AVAILABLE to play now.");
    }

    @FXML
    private void handleRefresh() {
        SoundPlayer.playClickSound();

        refreshCurrentPlayer();
        refreshAvailabilityList();
        infoLabel.setText("Availability list refreshed.");
    }

    @FXML
    private void handleMatchSelected() {
        SoundPlayer.playClickSound();

        Player player = Session.getPlayer();
        if (player == null) {
            infoLabel.setText("No logged-in player found.");
            return;
        }

        LiveRow selected = availabilityTable.getSelectionModel().getSelectedItem();
        if (selected == null) {
            infoLabel.setText("Select a player from the live list first.");
            return;
        }

        DatabaseManager.OperationResult result = DatabaseManager.quickMatchSinglesNow(player.getCmsId(), selected.getCmsId());
        Stage owner = (Stage) availabilityTable.getScene().getWindow();
        if (!result.success) {
            UiTheme.showMessage(owner,
                    javafx.scene.control.Alert.AlertType.WARNING,
                    "Quick Match Failed",
                    "Could not auto-book slot",
                    result.message);
            infoLabel.setText(result.message);
            refreshCurrentPlayer();
            refreshAvailabilityList();
            return;
        }

        UiTheme.showMessage(owner,
                javafx.scene.control.Alert.AlertType.INFORMATION,
                "Quick Match Confirmed",
                "Singles slot booked for both players",
                result.message);

        refreshCurrentPlayer();
        refreshAvailabilityList();
        infoLabel.setText(result.message);
    }

    @FXML
    private void handleBack() {
        SoundPlayer.playClickSound();

        try {
            FXMLLoader loader = new FXMLLoader(
                getClass().getResource("/com/tt/dashboard.fxml")
            );
            Stage stage = (Stage) availabilityTable.getScene().getWindow();
            UiTheme.switchScene(stage, loader.load());
            stage.show();
        } catch (Exception e) {
            infoLabel.setText("Could not navigate back to dashboard.");
        }
    }

    private void refreshCurrentPlayer() {
        Player current = Session.getPlayer();
        Player refreshed = DatabaseManager.getPlayerById(current.getCmsId());
        if (refreshed != null) {
            Session.setPlayer(refreshed);
            myCreditsLabel.setText("Credits: " + refreshed.getWeeklyCredits());
            boolean available = DatabaseManager.isAvailableToPlayNow(refreshed.getCmsId());
            myStatusLabel.setText(available ? "Status: AVAILABLE NOW" : "Status: OFFLINE");
            toggleAvailabilityButton.setText(available ? "Go Offline" : "Available to Play Now");
        }
    }

    private void refreshAvailabilityList() {
        availabilityTable.getItems().clear();

        Player player = Session.getPlayer();
        List<DatabaseManager.LiveAvailablePlayer> rows = DatabaseManager.getLiveAvailablePlayers(player.getCmsId());
        for (DatabaseManager.LiveAvailablePlayer row : rows) {
            availabilityTable.getItems().add(new LiveRow(
                row.name,
                row.cmsId,
                row.eloRating,
                row.updatedAt
            ));
        }

        if (rows.isEmpty()) {
            infoLabel.setText("No players are currently available.");
        }
    }
}
