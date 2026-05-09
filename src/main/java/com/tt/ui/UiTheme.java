package com.tt.ui;

import javafx.animation.FadeTransition;
import javafx.animation.PauseTransition;
import javafx.animation.ScaleTransition;
import javafx.animation.SequentialTransition;
import javafx.animation.TranslateTransition;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.util.Duration;

import java.util.Objects;

public final class UiTheme {

	private static final String STYLESHEET = Objects.requireNonNull(
			UiTheme.class.getResource("/com/tt/styles.css")
	).toExternalForm();

	private UiTheme() {
	}

	public static void apply(Scene scene) {
		if (scene == null) {
			return;
		}

		if (!scene.getStylesheets().contains(STYLESHEET)) {
			scene.getStylesheets().add(STYLESHEET);
		}

		Parent root = scene.getRoot();
		if (root == null) {
			return;
		}

		if (!root.getStyleClass().contains("tt-root")) {
			root.getStyleClass().add("tt-root");
		}

		root.setOpacity(0.0);
		FadeTransition fade = new FadeTransition(Duration.millis(260), root);
		fade.setFromValue(0.0);
		fade.setToValue(1.0);
		fade.play();

		decorate(root);
	}

	public static void apply(Dialog<?> dialog) {
		if (dialog == null) {
			return;
		}

		DialogPane pane = dialog.getDialogPane();
		if (pane == null) {
			return;
		}

		if (!pane.getStylesheets().contains(STYLESHEET)) {
			pane.getStylesheets().add(STYLESHEET);
		}

		if (!pane.getStyleClass().contains("tt-root")) {
			pane.getStyleClass().add("tt-root");
		}

		Scene scene = pane.getScene();
		if (scene != null && !scene.getStylesheets().contains(STYLESHEET)) {
			scene.getStylesheets().add(STYLESHEET);
		}

		decorate(pane);
	}

	public static void switchScene(Stage stage, Parent root) {
		if (stage == null || root == null) {
			return;
		}

		boolean wasMaximized = stage.isMaximized();
		boolean wasFullScreen = stage.isFullScreen();

		Scene current = stage.getScene();
		double width = current != null ? current.getWidth() : stage.getWidth();
		double height = current != null ? current.getHeight() : stage.getHeight();

		Scene scene = new Scene(root, Math.max(width, 1), Math.max(height, 1));
		apply(scene);
		stage.setScene(scene);
		if (!wasMaximized && !wasFullScreen) {
			stage.sizeToScene();
		}
		stage.setMaximized(wasMaximized);
		stage.setFullScreen(wasFullScreen);
	}

	public static void showMessage(Stage owner, Alert.AlertType type, String title, String header, String content) {
		if (owner == null) {
			return;
		}

		try {
			FXMLLoader loader = new FXMLLoader(UiTheme.class.getResource("/com/tt/app_message_dialog.fxml"));
			Parent root = loader.load();
			AppMessageDialogController controller = loader.getController();
			controller.configure(type, title, header, content);

			Stage dialogStage = new Stage();
			dialogStage.initOwner(owner);
			dialogStage.initModality(Modality.WINDOW_MODAL);
			dialogStage.initStyle(StageStyle.UNDECORATED);
			controller.setStage(dialogStage);

			Scene scene = new Scene(root);
			apply(scene);
			dialogStage.setScene(scene);
			dialogStage.setOnShown(event -> {
				double x = owner.getX() + (owner.getWidth() - dialogStage.getWidth()) / 2;
				double y = owner.getY() + (owner.getHeight() - dialogStage.getHeight()) / 2;
				dialogStage.setX(x);
				dialogStage.setY(y);
			});
			dialogStage.showAndWait();
		} catch (Exception e) {
			System.out.println("Could not open themed popup: " + e.getMessage());
		}
	}

	private static void decorate(Node node) {
		if (node instanceof Button button) {
			installButtonHover(button);
		}

		if (node instanceof Label label) {
			installMessageFeedback(label);
		}

		if (node instanceof Parent parent) {
			for (Node child : parent.getChildrenUnmodifiable()) {
				decorate(child);
			}
		}
	}

	private static void installButtonHover(Button button) {
		button.setOnMouseEntered(event -> scale(button, 1.04));
		button.setOnMouseExited(event -> scale(button, 1.0));
		button.setOnMousePressed(event -> {
			SoundManager.playClickSound();
			scale(button, 0.98);
		});
		button.setOnMouseReleased(event -> scale(button, button.isHover() ? 1.04 : 1.0));
	}

	private static void scale(Node node, double targetScale) {
		ScaleTransition transition = new ScaleTransition(Duration.millis(120), node);
		transition.setToX(targetScale);
		transition.setToY(targetScale);
		transition.play();
	}

	private static void installMessageFeedback(Label label) {
		label.textProperty().addListener((obs, oldText, newText) -> {
			if (newText == null || newText.isBlank()) {
				return;
			}

			String normalized = newText.toLowerCase();
			boolean looksError = normalized.contains("invalid")
					|| normalized.contains("error")
					|| normalized.contains("denied")
					|| normalized.contains("please")
					|| normalized.contains("no ");

			if (looksError) {
				label.getStyleClass().remove("message-success");
				if (!label.getStyleClass().contains("message-error")) {
					label.getStyleClass().add("message-error");
				}
				shake(label);
			} else {
				label.getStyleClass().remove("message-error");
				if (!label.getStyleClass().contains("message-success")) {
					label.getStyleClass().add("message-success");
				}
				successPulse(label);
			}
		});
	}

	private static void shake(Node node) {
		TranslateTransition shake = new TranslateTransition(Duration.millis(60), node);
		shake.setFromX(-5);
		shake.setToX(5);
		shake.setCycleCount(6);
		shake.setAutoReverse(true);
		shake.setOnFinished(event -> node.setTranslateX(0));
		shake.play();
	}

	private static void successPulse(Node node) {
		node.setOpacity(0.3);
		FadeTransition fadeIn = new FadeTransition(Duration.millis(170), node);
		fadeIn.setFromValue(0.3);
		fadeIn.setToValue(1.0);

		PauseTransition pause = new PauseTransition(Duration.seconds(2));

		FadeTransition fadeOut = new FadeTransition(Duration.millis(240), node);
		fadeOut.setFromValue(1.0);
		fadeOut.setToValue(0.75);

		SequentialTransition sequence = new SequentialTransition(fadeIn, pause, fadeOut);
		sequence.play();
	}
}

