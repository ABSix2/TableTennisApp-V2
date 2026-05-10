package com.tt.controllers;

import com.tt.Session;
import com.tt.database.DatabaseManager;
import com.tt.models.Player;
import com.tt.ui.UiTheme;
import com.tt.ui.SoundPlayer;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.fxml.FXMLLoader;
import javafx.stage.Stage;

public class LoginController
{
    @FXML private TextField cmsField;
    @FXML private PasswordField passwordField;
    @FXML private Label errorLabel;

    @FXML
    private void handleLogin()
    {
        SoundPlayer.playClickSound();

        String cms = cmsField.getText().trim();
        String password = passwordField.getText().trim();

        if (cms.isEmpty() || password.isEmpty())
        {
            errorLabel.setText("Fill in all the Fields!");
            errorLabel.setVisible(true);
            return;
        }

        boolean success = DatabaseManager.checkLogin(cms, password); // Checking in the database

        if(success)
        {
            Player player = DatabaseManager.getPlayerById(cms);
            Session.setPlayer(player);
            if (player != null) {
                System.out.println("Welcome " + player.getName() + "!");
            }
            try {
                FXMLLoader loader = new FXMLLoader(
                        getClass().getResource("/com/tt/dashboard.fxml")
                );
                Stage stage = (Stage) cmsField.getScene().getWindow();
                UiTheme.switchScene(stage, loader.load());
            } catch (Exception e) {
                System.out.println("Error opening signup: " + e.getMessage());
            }

        }
        else
        {
            errorLabel.setText("Invalid CMS ID or Password!");
            errorLabel.setVisible(true);
        }

    }

    @FXML
    private void handleSignUp() {
        SoundPlayer.playClickSound();

        try {
            FXMLLoader loader = new FXMLLoader(
                    getClass().getResource("/com/tt/signup.fxml")
            );
            Stage stage = (Stage) cmsField.getScene().getWindow();
            UiTheme.switchScene(stage, loader.load());
        } catch (Exception e) {
            System.out.println("Error opening signup: " + e.getMessage());
        }
    }
}
