package com.tt.controllers;

import com.tt.database.DatabaseManager;
import com.tt.ui.UiTheme;
import com.tt.ui.SoundPlayer;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.stage.Stage;

public class SignUpController
{
    @FXML private TextField nameField;
    @FXML private TextField cmsField;
    @FXML private TextField emailField;
    @FXML private TextField referralField;
    @FXML private PasswordField passwordField;
    @FXML private Label errorLabel;

    @FXML
    private void handleSignUp()
    {
        SoundPlayer.playClickSound();

        String name = nameField.getText().trim();
        String cms      = cmsField.getText().trim();
        String email    = emailField.getText().trim();
        String referral = referralField.getText().trim();
        String password = passwordField.getText().trim();

        // now need to check the fields
        if (name.isEmpty() || cms.isEmpty() ||
                email.isEmpty() || password.isEmpty()) {
            showError("Please fill in all fields!");
            return;}

                                             // checking that CMS ID is numeric
        if (!cms.matches("\\d+")) {     //checks if a string fits a pattern. The pattern "\\d+" means:\\d = any digit (0-9 + = one or more of them
            showError("CMS ID must be numbers only!");
            return;
        }
            // Checking for the email format
        if (!email.contains("@")) {
            showError("Please enter a valid email!");
            return;
        }
                                        // Checking password length
        if (password.length() < 6) {
            showError("Password must be at least 6 characters!");
            return;
        }

        // Trying  to register in database
        boolean success = DatabaseManager.registerPlayer(name, cms, email, password, referral);

        if (success) {
            System.out.println("Account created! Going back to login...");
            handleBackToLogin();
        } else {
            showError("Signup failed. Check duplicate info or referral CMS ID.");
        }
    }


    @FXML
    private void handleBackToLogin()
    {
        SoundPlayer.playClickSound();

        try {
            FXMLLoader loader = new FXMLLoader(
                    getClass().getResource("/com/tt/login.fxml")
            );
            Stage stage = (Stage) nameField.getScene().getWindow();
            UiTheme.switchScene(stage, loader.load());
        } catch (Exception e) {
            System.out.println("Error going back to login: " + e.getMessage());
        }
    }

    private void showError(String message) {
        errorLabel.setText(message);
        errorLabel.setVisible(true);
    }

}
