package com.tt.controllers;

import com.tt.Session;
import com.tt.database.DatabaseManager;
import com.tt.models.Player;
import com.tt.models.Slot;
import com.tt.ui.UiTheme;
import com.tt.ui.SoundPlayer;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.stage.Stage;

import java.util.HashMap;
import java.util.List;
import java.util.Map;




public class MatchResultController {

    @FXML private ComboBox<String> slotCombo;
    @FXML private ComboBox<String> winnerCombo;
    @FXML private ComboBox<String> winnerCombo2;
    @FXML private Label statusLabel;

    private final Map<String, Integer> slotLabelToId = new HashMap<>(); //This map helps us convert the text shown in the dropdown back into the real slot ID from the database.
    private final Map<String, String> winnerLabelToCmsId = new HashMap<>();

    public void initialize() {
        if (Session.getPlayer() == null) {
            statusLabel.setText("No logged-in player found.");
            return;
        }

        DatabaseManager.processLifecycleMaintenance();
        loadEligibleSlots();

        winnerCombo2.setVisible(false);
        winnerCombo2.setManaged(false);

        slotCombo.setOnAction(e -> loadParticipantsForSelectedSlot()); //when the user picks a slot, load the players for that slot

    }


    private void loadEligibleSlots() {
        // Clear old UI + map data before loading fresh values
        slotCombo.getItems().clear();
        slotLabelToId.clear();

        List<Slot> eligibleSlots =
                DatabaseManager.getEligibleSlotsForResultEntry(Session.getPlayer().getCmsId());

        for (Slot slot : eligibleSlots) {
            String dayOrDate = firstNonBlank(slot.getDay(), slot.getSlotDate(), "Slot " + slot.getId());
            String timeText = firstNonBlank(slot.getTime(), "Time N/A");
            String label = dayOrDate + " | " + timeText + " | Table " + slot.getTableId();
            slotLabelToId.put(label, slot.getId());
            slotCombo.getItems().add(label);
        }

        if (eligibleSlots.isEmpty()) {
            statusLabel.setText("No eligible slots currently available for result entry.");
        } else {
            statusLabel.setText("Select a slot to load players.");
        }
    }

    private void loadParticipantsForSelectedSlot() {
        // Reset winner dropdowns whenever slot changes
        winnerCombo.getItems().clear();
        winnerCombo2.getItems().clear();
        winnerLabelToCmsId.clear();

        String selectedSlotLabel = slotCombo.getValue();
        if (selectedSlotLabel == null) {
            winnerCombo2.setVisible(false);
            winnerCombo2.setManaged(false);
            return;
        }

        Integer slotId = slotLabelToId.get(selectedSlotLabel);
        if (slotId == null) {
            statusLabel.setText("Invalid slot selection.");
            return;
        }

        String matchType = DatabaseManager.getSlotMatchType(slotId);
        List<DatabaseManager.SlotParticipant> participants =
                DatabaseManager.getBookedParticipantsForSlot(slotId);
        statusLabel.setText("Participants found: " + participants.size());

        boolean isDoubles = "Doubles".equalsIgnoreCase(matchType);
        winnerCombo2.setVisible(isDoubles);
        winnerCombo2.setManaged(isDoubles);

        for (DatabaseManager.SlotParticipant participant : participants) {
            String display = participant.getDisplayText(); // Ali (CMS123)
            winnerLabelToCmsId.put(display, participant.getCmsId());
            winnerCombo.getItems().add(display);
            winnerCombo2.getItems().add(display);
        }

        if (isDoubles) {
            statusLabel.setText("Doubles selected: choose 2 winners.");
        } else {
            statusLabel.setText("Singles selected: choose 1 winner.");
        }
    }


    @FXML
    private void handleSubmitResult() {
        SoundPlayer.playClickSound();

        String selectedSlotLabel = slotCombo.getValue();
        if (selectedSlotLabel == null) {
            statusLabel.setText("Please select a slot.");
            return;
        }

        Integer slotId = slotLabelToId.get(selectedSlotLabel);
        if (slotId == null) {
            statusLabel.setText("Invalid slot selected.");
            return;
        }

        String matchType = DatabaseManager.getSlotMatchType(slotId);
        if (matchType == null) {
            statusLabel.setText("Could not detect match type.");
            return;
        }

        String winner1Display = winnerCombo.getValue();
        if (winner1Display == null) {
            statusLabel.setText("Please select winner 1.");
            return;
        }
        String winner1Cms = winnerLabelToCmsId.get(winner1Display);

        DatabaseManager.OperationResult result;
        if (matchType.equalsIgnoreCase("Singles")) {
            result = DatabaseManager.saveResultInternal(slotId, "Singles", winner1Cms, null);
        } else if (matchType.equalsIgnoreCase("Doubles")) {
            String winner2Display = winnerCombo2.getValue();
            if (winner2Display == null) {
                statusLabel.setText("Please select winner 2.");
                return;
            }

            String winner2Cms = winnerLabelToCmsId.get(winner2Display);
            if (winner1Cms.equals(winner2Cms)) {
                statusLabel.setText("Please select two different winners.");
                return;
            }

            result = DatabaseManager.saveResultInternal(slotId, "Doubles", winner1Cms, winner2Cms);
        } else {
            statusLabel.setText("Unsupported match type.");
            return;
        }

        if (result.success) {
            loadEligibleSlots();
            winnerCombo.getItems().clear();
            winnerCombo2.getItems().clear();
            statusLabel.setText(result.message);
        } else {
            statusLabel.setText(result.message);
        }
    }

    @FXML
    private void handleSuggestPairings() {
        SoundPlayer.playClickSound();

        String selectedSlotLabel = slotCombo.getValue();
        if (selectedSlotLabel == null) {
            statusLabel.setText("Select a slot first to suggest pairings.");
            return;
        }

        Integer slotId = slotLabelToId.get(selectedSlotLabel);
        if (slotId == null) {
            statusLabel.setText("Invalid slot selection.");
            return;
        }

        List<String> lines = DatabaseManager.suggestPairingsForSlot(slotId);
        statusLabel.setText(String.join(" | ", lines));
    }



    @FXML private void handleBack()
    {
        SoundPlayer.playClickSound();

        try {
            FXMLLoader loader = new FXMLLoader(
                    getClass().getResource("/com/tt/dashboard.fxml")
            );
            Stage stage = (Stage) statusLabel.getScene().getWindow();
            UiTheme.switchScene(stage, loader.load());
        } catch (Exception e) {
            System.out.println("Error going back to dashboard: " + e.getMessage());
        }
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return "";
    }


}
