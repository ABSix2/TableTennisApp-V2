package com.tt.controllers;

import com.tt.Session;
import com.tt.database.DatabaseManager;
import com.tt.models.Player;
import com.tt.models.Slot;
import com.tt.ui.UiTheme;
import com.tt.ui.SoundPlayer;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

public class BookingController {

    @FXML private Label dayLabel;
    @FXML private Label creditLabel;
    @FXML private Label statusLabel;
    @FXML private VBox table1Container;
    @FXML private VBox table2Container;
    @FXML private Pane modalOverlay;

    @FXML
    private void initialize() {
        DatabaseManager.processLifecycleMaintenance();
        Player player = Session.getPlayer();
        Player refreshed = DatabaseManager.getPlayerById(player.getCmsId());
        if (refreshed != null) {
            Session.setPlayer(refreshed);
            player = refreshed;
        }
        creditLabel.setText("Credits: " + player.getWeeklyCredits());
        LocalDate activeBookingDate = getActiveBookingDate();
        dayLabel.setText("Book a Slot - " + activeBookingDate.getDayOfWeek());
        DatabaseManager.ensureSlotsForWeek(activeBookingDate);
        List<Slot> slots = DatabaseManager.getAvailableSlots(activeBookingDate);

        if (slots.isEmpty()) {
            statusLabel.setText("No slots available for this day yet.");
        } else {
            statusLabel.setText("Choose a slot to book.");
        }


        for (Slot slot : slots) {
            if (isPastSlot(slot)) {
                continue;
            }
            Button btn = new Button(buildSlotButtonText(slot));
            btn.setPrefWidth(240);
            btn.setMaxWidth(260);
            btn.setPrefHeight(50);
            btn.setWrapText(true);
            btn.setOnAction(e -> handleSlotClick(slot));
            if (slot.getTableNumber() == 1) {
                table1Container.getChildren().add(btn);
            } else {
                table2Container.getChildren().add(btn);
            }
        }
    }

    @FXML
    private void handleBack() {
        SoundPlayer.playClickSound();

        try {
             FXMLLoader loader = new FXMLLoader(
                    getClass().getResource("/com/tt/dashboard.fxml")
            );
            Stage stage = (Stage) dayLabel.getScene().getWindow();
            UiTheme.switchScene(stage, loader.load());
        } catch (Exception e) {
            System.out.println("Error going back: " + e.getMessage());
            e.printStackTrace();
        }


    }
    private void handleSlotClick(Slot slot){
        SoundPlayer.playClickSound();

        Player player = Session.getPlayer();
        if (isPastSlot(slot)) {
            showThemedAlert(
                    Alert.AlertType.WARNING,
                    "Booking Error",
                    "Slot Already Passed",
                    "You cannot book a slot that has already ended."
            );
            return;
        }

        if (player.getWeeklyCredits() <= 0) {
            showThemedAlert(
                    Alert.AlertType.ERROR,
                    "Booking Error",
                    "No Credits Remaining",
                    "You have no credits left for this week. Please wait until next week to book again."
            );
        }
        else if(DatabaseManager.hasPlayerAlreadyBooked(slot.getId(), player.getCmsId()))
        {
            showThemedAlert(
                    Alert.AlertType.WARNING,
                    "Already Booked",
                    "You have already booked this slot",
                    "A player can only book a slot once."
            );
        }
        else
        {
            String matchType = showBookingTypeDialog(slot);
            if (matchType == null) {
                return;
            }

            String existingType = DatabaseManager.getSlotMatchType(slot.getId());
            if(existingType != null && !existingType.equalsIgnoreCase(matchType))
            {
                showThemedAlert(
                        Alert.AlertType.WARNING,
                        "Type Mismatch",
                        "Slot already started as " + existingType,
                        "You cannot change this slot to " + matchType + "."
                );
                return;
            }

            if(!DatabaseManager.hasCapacityForMatchType(slot.getId(), matchType))
            {
                int current = DatabaseManager.getBookingCount(slot.getId(), matchType);
                int capacity = matchType.equalsIgnoreCase("Singles") ? 2 : 4;

                showThemedAlert(
                        Alert.AlertType.WARNING,
                        "Capacity Full",
                        "This slot is full for " + matchType,
                        "Booked: " + current + "/" + capacity + " players."
                );
                return;
            }

            DatabaseManager.BookingResult result = DatabaseManager.bookSlotWithCredit(player.getCmsId(), slot.getId(), matchType);
            if (!result.success) {
                showThemedAlert(
                        Alert.AlertType.ERROR,
                        "Booking Failed",
                        "Could not book slot",
                        result.message
                );
                return;
            }

            Player updatedPlayer = DatabaseManager.getPlayerById(player.getCmsId());
            if (updatedPlayer != null) {
                Session.setPlayer(updatedPlayer);
            }

            showThemedAlert(
                    Alert.AlertType.INFORMATION,
                    "Booking Confirmed",
                    "Booked " + matchType + " successfully",
                    "See you at the table!"
            );

            refreshSlotsForDay();
        }

    }

    private String showBookingTypeDialog(Slot slot) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/com/tt/booking_match_type_dialog.fxml"));
            Parent root = loader.load();

            BookingMatchTypeDialogController controller = loader.getController();
            controller.setSlotDetails(slot.getTableNumber(), slot.getTime());

            Stage owner = (Stage) dayLabel.getScene().getWindow();
            Stage dialogStage = new Stage();
            dialogStage.initOwner(owner);
            dialogStage.initModality(Modality.WINDOW_MODAL);
            dialogStage.initStyle(StageStyle.UNDECORATED);
            Scene scene = new Scene(root);
            UiTheme.apply(scene);
            dialogStage.setScene(scene);

            toggleParentOverlay(true);
            dialogStage.setOnHidden(event -> toggleParentOverlay(false));
            dialogStage.setOnShown(event -> {
                double x = owner.getX() + (owner.getWidth() - dialogStage.getWidth()) / 2;
                double y = owner.getY() + (owner.getHeight() - dialogStage.getHeight()) / 2;
                dialogStage.setX(x);
                dialogStage.setY(y);
            });

            dialogStage.showAndWait();
            return controller.getSelectedMatchType();
        } catch (Exception e) {
            showThemedAlert(
                    Alert.AlertType.ERROR,
                    "Booking Error",
                    "Unable to open booking dialog",
                    "Please try again."
            );
            return null;
        }
    }

    private void toggleParentOverlay(boolean visible) {
        if (modalOverlay == null) {
            return;
        }
        modalOverlay.setVisible(visible);
        modalOverlay.setManaged(visible);
    }

    private void showThemedAlert(Alert.AlertType type, String title, String header, String content) {
        Stage owner = (Stage) dayLabel.getScene().getWindow();
        UiTheme.showMessage(owner, type, title, header, content);
    }

    private void refreshSlotsForDay(){
        table1Container.getChildren().clear();
        table2Container.getChildren().clear();

        Player player = Session.getPlayer();
        creditLabel.setText("Credits: " + player.getWeeklyCredits());
        LocalDate activeBookingDate = getActiveBookingDate();
        dayLabel.setText("Book a Slot - " + activeBookingDate.getDayOfWeek());
        List<Slot> slots = DatabaseManager.getAvailableSlots(activeBookingDate);

        if (slots.isEmpty()) {
            statusLabel.setText("No slots available for this day yet.");
        } else {
            statusLabel.setText("Choose a slot to book.");
        }


        for (Slot slot : slots) {
            if (isPastSlot(slot))
                continue;
            Button btn = new Button(buildSlotButtonText(slot));
            btn.setPrefWidth(240);
            btn.setMaxWidth(260);
            btn.setPrefHeight(50);
            btn.setWrapText(true);
            btn.setOnAction(e -> handleSlotClick(slot));
            if (slot.getTableNumber() == 1) {
                table1Container.getChildren().add(btn);
            } else {
                table2Container.getChildren().add(btn);
            }
        }
    }

    private String buildSlotButtonText(Slot slot) {
        String matchType = DatabaseManager.getSlotMatchType(slot.getId());
        if (matchType == null) {
            return slot.getTime();
        }

        int current = DatabaseManager.getBookingCount(slot.getId(), matchType);
        int capacity = "Singles".equalsIgnoreCase(matchType) ? 2 : 4;
        return slot.getTime() + "  (" + current + "/" + capacity + ")";
    }

    // need to check if the time has passed for the slot
    private boolean isPastSlot(Slot slot) {
        String[] timeParts = slot.getTime().split("-");
        String endTimeText = timeParts[1].trim();

        LocalDate slotDate = LocalDate.parse(slot.getSlotDate()); // yyyy-MM-dd
        LocalTime endTime = LocalTime.parse(endTimeText, DateTimeFormatter.ofPattern("H:mm"));

        LocalDateTime slotEnd = LocalDateTime.of(slotDate, endTime);
        return LocalDateTime.now().isAfter(slotEnd);
    }


    // on Sat and Sun return for Monday slots
    private LocalDate getActiveBookingDate() {
        LocalDate today = LocalDate.now();
        DayOfWeek dow = today.getDayOfWeek();

        if (dow == DayOfWeek.SATURDAY) return today.plusDays(2);
        if (dow == DayOfWeek.SUNDAY) return today.plusDays(1);
        return today;
    }


}
