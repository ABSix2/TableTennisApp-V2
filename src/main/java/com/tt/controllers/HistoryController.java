package com.tt.controllers;

import com.tt.Session;
import com.tt.database.DatabaseManager;
import com.tt.ui.UiTheme;
import com.tt.ui.SoundPlayer;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.stage.Stage;

import java.util.List;

public class HistoryController {

    @FXML private TableView<HistoryEntryView> historyTable;
    @FXML private TableColumn<HistoryEntryView, String> dateColumn;
    @FXML private TableColumn<HistoryEntryView, String> categoryColumn;
    @FXML private TableColumn<HistoryEntryView, String> detailsColumn;
    @FXML private Label statusLabel;

    public static class HistoryEntryView {
        private final String happenedAt;
        private final String category;
        private final String details;

        public HistoryEntryView(String happenedAt, String category, String details) {
            this.happenedAt = happenedAt;
            this.category = category;
            this.details = details;
        }

        public String getHappenedAt() {
            return happenedAt;
        }

        public String getCategory() {
            return category;
        }

        public String getDetails() {
            return details;
        }
    }

    public void initialize() {
        dateColumn.setCellValueFactory(new PropertyValueFactory<>("happenedAt"));
        categoryColumn.setCellValueFactory(new PropertyValueFactory<>("category"));
        detailsColumn.setCellValueFactory(new PropertyValueFactory<>("details"));
        historyTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);

        if (Session.getPlayer() == null) {
            statusLabel.setText("No logged-in player.");
            return;
        }

        List<DatabaseManager.HistoryEntry> history = DatabaseManager.getPlayerHistory(Session.getPlayer().getCmsId());
        historyTable.getItems().clear();

        for (DatabaseManager.HistoryEntry row : history) {
            historyTable.getItems().add(new HistoryEntryView(row.happenedAt, row.category, row.details));
        }

        if (history.isEmpty()) {
            statusLabel.setText("No history entries available yet.");
        } else {
            statusLabel.setText("Showing " + history.size() + " entries.");
        }
    }

    @FXML
    private void handleBack() {
        SoundPlayer.playClickSound();

        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/com/tt/dashboard.fxml"));
            Stage stage = (Stage) historyTable.getScene().getWindow();
            UiTheme.switchScene(stage, loader.load());
            stage.show();
        } catch (Exception e) {
            statusLabel.setText("Could not go back to dashboard.");
        }
    }
}
