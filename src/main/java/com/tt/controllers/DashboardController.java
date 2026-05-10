package com.tt.controllers;

import com.tt.Session;
import com.tt.database.DatabaseManager;
import com.tt.models.Player;
import com.tt.ui.UiTheme;
import com.tt.ui.SoundPlayer;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.Button;
import javafx.stage.Stage;


public class DashboardController {

    @FXML private Label welcomeLabel;
    @FXML private Label creditLabel;
    @FXML private Label penaltyLabel;
    @FXML private Label roleLabel;
    @FXML private Label referralLabel;
    @FXML private Button adminPenaltyButton;


    public void initialize()
    {
       Player player = Session.getPlayer();
        DatabaseManager.processLifecycleMaintenance();
        Player refreshed = DatabaseManager.getPlayerById(Session.getPlayer().getCmsId());
        Session.setPlayer(refreshed);
        player = refreshed;
        welcomeLabel.setText("Hi " + player.getName());
        creditLabel.setText("Weekly Credits: " + player.getWeeklyCredits());
        penaltyLabel.setText("Penalties: " + player.getPenaltyCount());
        roleLabel.setText("Role: " + player.getUserRole());
        referralLabel.setText(player.getReferredByCmsId() == null ? "Referral: -" : "Referral: " + player.getReferredByCmsId());

        boolean isAdmin = player.isAdmin();
        adminPenaltyButton.setVisible(isAdmin);
        adminPenaltyButton.setManaged(isAdmin);
    }

    @FXML private void handleBooking()
    {
        SoundPlayer.playClickSound();

        Stage stage = (Stage) welcomeLabel.getScene().getWindow();
        try {
            FXMLLoader loader = new FXMLLoader(
                    getClass().getResource("/com/tt/booking.fxml")
            );
            UiTheme.switchScene(stage, loader.load());
            stage.show();
        } catch (Exception e) {
            System.out.println("Error opening booking: " + e.getMessage());
            e.printStackTrace();}

    }

    @FXML private void handleLeaderboard()
    {
        SoundPlayer.playClickSound();

        Stage stage = (Stage) welcomeLabel.getScene().getWindow();
        try {
            FXMLLoader loader = new FXMLLoader(
                    getClass().getResource("/com/tt/leaderboard.fxml")
            );
            UiTheme.switchScene(stage, loader.load());
            stage.show();
        } catch (Exception e) {
            System.out.println("Error opening leaderboard: " + e.getMessage());
            e.printStackTrace();}
    }

    @FXML private void handleMatches()
    {
        SoundPlayer.playClickSound();

        Stage stage = (Stage) welcomeLabel.getScene().getWindow();
        try {
            FXMLLoader loader = new FXMLLoader(
                    getClass().getResource("/com/tt/match_result.fxml")
            );
            UiTheme.switchScene(stage, loader.load());
            stage.show();
        } catch (Exception e) {
            System.out.println("Error opening Matches " + e.getMessage());
            e.printStackTrace();}
    }

    @FXML private void handleLiveBoard()
    {
        SoundPlayer.playClickSound();

        Stage stage = (Stage) welcomeLabel.getScene().getWindow();
        try {
            FXMLLoader loader = new FXMLLoader(
                    getClass().getResource("/com/tt/live_board.fxml")
            );
            UiTheme.switchScene(stage, loader.load());
            stage.show();
        } catch (Exception e) {
            System.out.println("Error opening live board: " + e.getMessage());
            e.printStackTrace();
        }
    }

    @FXML
    private void handleLogout() {
        SoundPlayer.playClickSound();

        Stage stage = (Stage) welcomeLabel.getScene().getWindow();

        Session.logout();
        try {
            FXMLLoader loader = new FXMLLoader(
                    getClass().getResource("/com/tt/login.fxml")
            );
            UiTheme.switchScene(stage, loader.load());
            stage.show();
        } catch (Exception e) {
            System.out.println("Logout error: " + e.getMessage());
            e.printStackTrace();
        }
    }

    @FXML
    private void handleAdminPenaltySweep() {
        SoundPlayer.playClickSound();

        Player player = Session.getPlayer();
        if (player == null || !DatabaseManager.runPenaltySweepAsAdmin(player.getCmsId())) {
            penaltyLabel.setText("Penalties: access denied");
            return;
        }

        Player refreshed = DatabaseManager.getPlayerById(player.getCmsId());
        if (refreshed != null) {
            Session.setPlayer(refreshed);
            penaltyLabel.setText("Penalties: " + refreshed.getPenaltyCount());
        }
    }

    @FXML
    private void handleHistory() {
        SoundPlayer.playClickSound();

        Stage stage = (Stage) welcomeLabel.getScene().getWindow();
        try {
            FXMLLoader loader = new FXMLLoader(
                    getClass().getResource("/com/tt/history.fxml")
            );
            UiTheme.switchScene(stage, loader.load());
            stage.show();
        } catch (Exception e) {
            System.out.println("Error opening history: " + e.getMessage());
            e.printStackTrace();
        }
    }
}
