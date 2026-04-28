package com.tt.controllers;

import com.tt.Session;
import com.tt.database.DatabaseManager;
import com.tt.models.Player;
import com.tt.models.Slot;
import com.tt.ui.UiTheme;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ChoiceDialog;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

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
            btn.setPrefWidth(150);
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
        try {
             FXMLLoader loader = new FXMLLoader(
                    getClass().getResource("/com/tt/dashboard.fxml")
            );
            Scene scene = new Scene(loader.load(), 500, 650);
            UiTheme.apply(scene);
            Stage stage = (Stage) dayLabel.getScene().getWindow();
            stage.setScene(scene);
        } catch (Exception e) {
            System.out.println("Error going back: " + e.getMessage());
            e.printStackTrace();
        }


    }
    private void handleSlotClick(Slot slot){
        Player player = Session.getPlayer();
        if (isPastSlot(slot)) {
            Alert alert = new Alert(Alert.AlertType.WARNING);
            alert.setTitle("Booking Error");
            alert.setHeaderText("Slot Already Passed");
            alert.setContentText("You cannot book a slot that has already ended.");
            alert.show();
            return;
        }

        if (player.getWeeklyCredits() <= 0) {
            Alert alert = new Alert(Alert.AlertType.ERROR);
            alert.setTitle("Booking Error");
            alert.setHeaderText("No Credits Remaining");
            alert.setContentText("You have no credits left for this week. Please wait until next week to book again.");
            alert.show();
        }
        else if(DatabaseManager.hasPlayerAlreadyBooked(slot.getId(), player.getCmsId()))
        {
            Alert alert = new Alert(Alert.AlertType.WARNING);
            alert.setTitle("Already Booked");
            alert.setHeaderText("You have already booked this slot");
            alert.setContentText("A player can only book a slot once.");
            alert.show();
        }
        else
        {
            ChoiceDialog <String> dialog = new ChoiceDialog<>("Singles", "Doubles"); // This creates a popup with dropdown
            dialog.setTitle("Book Slot");
            dialog.setHeaderText("Table " + slot.getTableNumber() + " (" + slot.getTime() + ")");
            dialog.setContentText("Select Match type:");

            dialog.showAndWait().ifPresent(matchType -> {   // wait waits for user to press option, if present checks if user pressed ok and mathType holds the answer


                String existingType = DatabaseManager.getSlotMatchType(slot.getId());
               if(existingType != null && !existingType.equalsIgnoreCase(matchType))
               {
                   Alert alert = new Alert(Alert.AlertType.WARNING);
                   alert.setTitle("Type Mismatch");
                   alert.setHeaderText("Slot already started as " + existingType);
                   alert.setContentText("You cannot change this slot to " + matchType + ".");
                   alert.show();
                   return;
               }

               if(!DatabaseManager.hasCapacityForMatchType(slot.getId(), matchType))
               {
                   int current = DatabaseManager.getBookingCount(slot.getId(), matchType);
                   int capacity = matchType.equalsIgnoreCase("Singles") ? 2 : 4;

                   Alert alert = new Alert(Alert.AlertType.WARNING);
                   alert.setTitle("Capacity Full");
                   alert.setHeaderText("This slot is full for " + matchType);
                   alert.setContentText("Booked: " + current + "/" + capacity + " players.");
                   alert.show();
                   return;
               }

               DatabaseManager.BookingResult result = DatabaseManager.bookSlotWithCredit(player.getCmsId(), slot.getId(), matchType);
                if (!result.success) {
                    Alert alert = new Alert(Alert.AlertType.ERROR);
                    alert.setTitle("Booking Failed");
                    alert.setHeaderText("Could not book slot");
                    alert.setContentText(result.message);
                    alert.show();
                    return;
                }

                Player updatedPlayer = DatabaseManager.getPlayerById(player.getCmsId());
                if (updatedPlayer != null) {
                    Session.setPlayer(updatedPlayer);
                }

                Alert alert = new Alert(Alert.AlertType.INFORMATION);
                alert.setTitle("Booking Confirmed");
                alert.setHeaderText("Booked " + matchType + " successfully");
                alert.setContentText("See you at the table!");
                alert.show();

                refreshSlotsForDay();
            });
        }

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
            btn.setPrefWidth(150);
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

